package de.umr.lambda.rest.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import de.umr.chronicledb.event.store.event.SystemTimeWrapper;
import de.umr.chronicledb.event.wal.WriteAheadLog;
import de.umr.event.Event;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The {@link TransactionEngine}'s write-ahead log: one engine-wide {@link WriteAheadLog} plus the
 * stream-name to WAL-stream-id mapping it needs, since the log identifies streams numerically
 * rather than by name.
 *
 * <p>Ids are assigned on first use, never reused, and persisted next to the log
 * ({@code streamids.json}), so a stream keeps its id across restarts. A stream's schema is
 * (re-)registered with the log lazily, on the first record written for it in this JVM, using the
 * schema the {@link ChronicleEngine} holds for that stream — so a logged record is byte-identical
 * to what the primary index stores.
 *
 * <p>Durability follows the log's own model: a single {@link #log(String, Event, long)} buffers the
 * record and flushes once the in-memory page fills up, while {@link #logBatch(List)} closes the
 * batch with an explicit checkpoint (fsync), i.e. one group-commit barrier per batch.
 */
public class TransactionWal implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TransactionWal.class);

    /** Sub-directory of the engine's base path holding the WAL segment files. */
    private static final String WAL_DIR = "wal";
    /** The WAL name, i.e. the segment-file prefix. */
    private static final String WAL_NAME = "transaction";
    /** File the stream-name to stream-id mapping is persisted in. */
    private static final String STREAM_ID_FILE_NAME = "streamids.json";

    private static final ObjectMapper objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private final ChronicleEngine chronicleEngine;
    private final Path streamIdFile;
    private final WriteAheadLog wal;

    /** Stream name (upper case) to its WAL stream id. */
    private final Map<String, Long> streamIds;

    /** The ids whose schema has already been registered with the log in this JVM. */
    private final Set<Long> registeredIds = new HashSet<>();

    /** Next id to hand out; strictly increasing, ids of removed streams are not reused. */
    private long nextStreamId;

    /**
     * One event of a {@link #logBatch(List) batch}: the stream it goes to and the system time
     * assigned to it. The same entries drive the subsequent inserts into the engines, so the batch
     * is logged and applied in exactly the same order.
     */
    @Getter
    public static final class Entry {

        private final String streamName;
        private final Event event;
        private final long systemTime;

        public Entry(String streamName, Event event, long systemTime) {
            this.streamName = streamName.toUpperCase();
            this.event = event;
            this.systemTime = systemTime;
        }
    }

    /**
     * @param basePath        The engine's base path; the log lives in its {@code wal} sub-directory.
     * @param chronicleEngine The engine the logged events are applied to, consulted for stream schemas.
     */
    public TransactionWal(Path basePath, ChronicleEngine chronicleEngine) throws IOException {
        this.chronicleEngine = chronicleEngine;
        this.streamIdFile = basePath.resolve(STREAM_ID_FILE_NAME);
        this.wal = WriteAheadLog.createEmpty(basePath.resolve(WAL_DIR), WAL_NAME);
        this.streamIds = Files.exists(streamIdFile)
                ? objectMapper.readValue(streamIdFile.toFile(), new TypeReference<HashMap<String, Long>>() {})
                : new HashMap<>();
        this.nextStreamId = streamIds.values().stream().mapToLong(Long::longValue).max().orElse(-1L) + 1;
        log.info("Opened transaction WAL in '{}' with {} known stream id(s).",
                basePath.resolve(WAL_DIR), streamIds.size());
    }

    /**
     * Appends a single event to the log. To be called <em>before</em> the event is inserted into the
     * {@link ChronicleEngine}.
     *
     * @param streamName The stream the event is inserted into.
     * @param event      The event.
     * @param systemTime The system time assigned to the event.
     */
    public void log(String streamName, Event event, long systemTime) throws IOException {
        wal.insert(streamId(streamName), new SystemTimeWrapper(event, systemTime));
    }

    /**
     * Appends a whole batch to the log in one write and checkpoints it, so the complete batch is
     * durable before any of its events is inserted into the engines.
     *
     * @param batch The events in the order they will be applied.
     */
    public void logBatch(List<Entry> batch) throws IOException {
        if (batch.isEmpty())
            return;
        List<WriteAheadLog.BatchEntry> records = new ArrayList<>(batch.size());
        for (Entry entry : batch) {
            records.add(new WriteAheadLog.BatchEntry(
                    streamId(entry.getStreamName()),
                    new SystemTimeWrapper(entry.getEvent(), entry.getSystemTime())));
        }
        wal.writeBatch(records);
        wal.checkpoint();
    }

    /**
     * Drops {@code streamName}'s id mapping, so that a stream later registered under the same name
     * gets a fresh id and has its (possibly different) schema registered anew. Ids themselves are
     * never reused.
     */
    public synchronized void forget(String streamName) throws IOException {
        Long id = streamIds.remove(streamName.toUpperCase());
        if (id != null) {
            registeredIds.remove(id);
            persistStreamIds();
        }
    }

    /** @return The WAL stream id of {@code streamName}, or {@code null} if none is assigned yet. */
    public synchronized Long getStreamId(String streamName) {
        return streamIds.get(streamName.toUpperCase());
    }

    /** @return A snapshot of the stream-name to stream-id mapping. */
    public synchronized Map<String, Long> getStreamIds() {
        return Collections.unmodifiableMap(new HashMap<>(streamIds));
    }

    /** Makes everything logged so far durable. */
    public void checkpoint() throws IOException {
        wal.checkpoint();
    }

    /**
     * Replays every record that is on disk, in append order, into {@code handler} — the schema of
     * every known stream is registered first so records of all of them can be decoded. Reading only;
     * the log is left untouched. Records still buffered in memory are only included once they have
     * been flushed, so {@link #checkpoint()} first to see everything logged so far.
     *
     * @return The number of records replayed.
     */
    public synchronized long replay(WriteAheadLog.RecordHandler handler) throws IOException {
        for (Map.Entry<String, Long> entry : streamIds.entrySet()) {
            if (registeredIds.add(entry.getValue()))
                wal.registerSeries(entry.getValue(), chronicleEngine.getSchema(entry.getKey()));
        }
        return wal.replay(handler);
    }

    /**
     * Discards the whole log and starts over with an empty one. Only safe once everything logged is
     * durable in the {@link ChronicleEngine}, i.e. after it has been closed cleanly.
     */
    public void discard() throws IOException {
        wal.discard();
    }

    @Override
    public void close() throws IOException {
        wal.close();
    }

    /**
     * Resolves {@code streamName}'s id, assigning and persisting a fresh one on first use, and makes
     * sure the log knows the stream's schema in this JVM.
     */
    private synchronized long streamId(String streamName) throws IOException {
        String name = streamName.toUpperCase();
        Long id = streamIds.get(name);
        if (id == null) {
            id = nextStreamId++;
            streamIds.put(name, id);
            persistStreamIds();
            log.info("Assigned WAL stream id {} to stream '{}'.", id, name);
        }
        if (registeredIds.add(id))
            wal.registerSeries(id, chronicleEngine.getSchema(name));
        return id;
    }

    private void persistStreamIds() throws IOException {
        objectMapper.writeValue(streamIdFile.toFile(), streamIds);
    }
}

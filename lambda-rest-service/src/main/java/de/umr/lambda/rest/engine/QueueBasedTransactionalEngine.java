package de.umr.lambda.rest.engine;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.cursor.impl.FilterCursor;
import de.umr.chronicledb.common.query.cursor.impl.MapperCursor;
import de.umr.chronicledb.common.query.range.Range;
import de.umr.chronicledb.event.store.snapshot.SystemTimeSequenceLong;
import de.umr.chronicledb.event.store.snapshot.SystemTimeSequenceProvider;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.impl.SystemTimeEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.logical.True;
import de.umr.jepc.v2.api.EPProvider;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Filter;
import de.umr.jepc.v2.api.provider.EventSink;
import de.umr.jepc.v2.api.provider.ExternalStreamHandle;
import de.umr.jepc.v2.api.provider.NoSuchQueryException;
import de.umr.jepc.v2.api.provider.NoSuchStreamException;
import de.umr.jepc.v2.api.provider.QueryHandle;
import de.umr.jepc.v2.api.util.CollectingSink;
import de.umr.jepc.v2.bridges.nat.NativeBridge;
import de.umr.jepc.v2.provider.def.DefaultEPProvider;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.lang.QueryParseException;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Match;
import de.umr.lambda.rest.controller.common.response.VerifyResponse;
import de.umr.lambda.rest.engine.attentionindex.ATree;
import de.umr.lambda.rest.engine.messages.BookKeepingRecord;
import de.umr.lambda.rest.engine.messages.OperationQueuedEntry;
import de.umr.lambda.rest.engine.messages.OutgoingQueuedEntry;
import de.umr.lambda.rest.engine.messages.QueuedEntries;
import de.umr.lambda.rest.engine.messages.StorageOperationQueuedEntry;
import de.umr.lambda.rest.engine.util.PriorityPeekCursor;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/**
 * A transactional engine in which the writer thread is the only thread that touches the two
 * stores. Every public method turns its call into a message, puts it on one of four queues and
 * waits for the writer to hand back a result:
 *
 * <pre>
 *   metadata   - operations that change state (registerStream, subscribe, adjustTag, ...)
 *   incoming   - events to be written
 *   outgoing   - results produced by the subscriptions
 *   queryQueue - reads against the stores (verify, query, whatIf, ...)
 * </pre>
 *
 * The queues are drained in that order, metadata first. Because only the writer ever calls
 * into ChronicleEngine and JEPCEngine, there are no locks in this class.
 */
@Getter
public class QueueBasedTransactionalEngine implements SchemaProvider, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(QueueBasedTransactionalEngine.class);

    private static final String CREATE_OPERATION = "CREATE";
    private static final String REMOVE_OPERATION = "REMOVE";
    private static final String SYSTEM_TIME_START = "SYSTEMTIMESTART";
    private static final String SYSTEM_TIME_END = "SYSTEMTIMEEND";

    private static final String CONTRIBUTE_QUERY = "CONTRIBUTE_";
    private static final EventSchema CONTRIBUTE_QUERY_SCHEMA = new EventSchema(
            new Attribute("STREAM", Attribute.DataType.STRING),
            new Attribute("OPERATION", Attribute.DataType.STRING)
    );

    private static final String ADJUST_QUERY = "ADJUST_";
    private static final EventSchema ADJUST_QUERY_SCHEMA = new EventSchema(
            new Attribute("OLD_QUERY", Attribute.DataType.STRING),
            new Attribute("NEW_QUERY", Attribute.DataType.STRING)
    );

    private static final String CONTRIBUTE_INDEX = "CONTRIBUTE_INDEX";
    private static final String ADJUST_INDEX = "ADJUST_INDEX";

    static final String CONSUMER_QUERY_STREAM = "CONSUMERQUERIES";
    static final EventSchema CONSUMER_QUERY_SCHEMA = new EventSchema(
            new Attribute("TAG", Attribute.DataType.STRING),
            new Attribute("QUERY", Attribute.DataType.STRING),
            new Attribute("OPERATION", Attribute.DataType.STRING),
            new Attribute("URL", Attribute.DataType.STRING)
    );

    static final String ALL_STREAMS = "ALLSTREAMS";
    static final EventSchema ALL_STREAMS_SCHEMA = new EventSchema(
            new Attribute("NAME", Attribute.DataType.STRING),
            new Attribute("SCHEMA", Attribute.DataType.STRING),
            new Attribute("OPERATION", Attribute.DataType.STRING)
    );

    private final ChronicleEngine chronicleEngine;
    private final JEPCEngine jepcEngine;
    private final Path basePath;
    private static final String TXID_FILE_NAME = "txid.txt";

    private final BlockingQueue<OperationQueuedEntry> metadata = new LinkedBlockingQueue<>();

    private final BlockingQueue<QueuedEntries> incoming = new LinkedBlockingQueue<>(QUEUE_CAPACITY);

    private final BlockingQueue<OutgoingQueuedEntry> outgoing = new LinkedBlockingQueue<>();

    private final BlockingQueue<StorageOperationQueuedEntry> queryQueue = new LinkedBlockingQueue<>();

    private static final int QUEUE_CAPACITY = 100_000;
    private static final int MAX_BATCH_ENTRIES = 40960;
    private static final long IDLE_WAIT_MS = 5;
    private static final long SHUTDOWN_WAIT_MS = 10_000;
    private static final long APPLY_WAIT_MS = 60_000;

    private final AtomicLong appliedMetadataBatches = new AtomicLong();
    private final AtomicLong appliedMetadata = new AtomicLong();
    private final AtomicLong appliedBatches = new AtomicLong();
    private final AtomicLong appliedEvents = new AtomicLong();
    private final AtomicLong appliedResultBatches = new AtomicLong();
    private final AtomicLong appliedResults = new AtomicLong();
    private final AtomicLong appliedStorageOperations = new AtomicLong();

    private volatile boolean storageOperationRunning;

    private volatile boolean running;
    private volatile Thread writerThread;

    private final TransactionWal wal;

    private final Map<String, QueueingPersistingEventSink> resultSinks = new HashMap<>();
    private final SystemTimeSequenceProvider systemTimeSequenceProvider = new SystemTimeSequenceLong();

    public QueueBasedTransactionalEngine(String basePath, ChronicleEngine chronicleEngine, JEPCEngine jepcEngine) throws IOException {
        this.chronicleEngine = chronicleEngine;
        this.jepcEngine = jepcEngine;
        this.basePath = Paths.get(basePath);
        final Path txidFile = this.basePath.resolve(TXID_FILE_NAME);

        if (!Files.exists(this.basePath)) {
            log.debug("Storage-Directory does not exist. Creating.");
            Files.createDirectories(this.basePath);
        }

        if (Files.exists(txidFile)) {
            try (Stream<String> lines = Files.lines(txidFile)) {
                long recovered = lines
                        .findFirst()
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .map(Long::parseLong)
                        .orElse(0L);
                systemTimeSequenceProvider.loadSystemTimeSequence(recovered);
                log.info("Recovered systemTimeSequence={} from '{}'.", recovered, txidFile);
            }
        } else {
            Files.createFile(txidFile);
        }

        this.wal = new TransactionWal(this.basePath, chronicleEngine);

        if (!chronicleEngine.streamExists(CONSUMER_QUERY_STREAM)) {
            chronicleEngine.registerStream(CONSUMER_QUERY_STREAM, CONSUMER_QUERY_SCHEMA);
            log.info("Registered fixed consumer-query stream '{}' in ChronicleEngine.", CONSUMER_QUERY_STREAM);
        }
        if (!chronicleEngine.streamExists(ALL_STREAMS)) {
            chronicleEngine.registerStream(ALL_STREAMS, ALL_STREAMS_SCHEMA);
            log.info("Registered fixed stream '{}' in ChronicleEngine.", ALL_STREAMS);
        }

        restoreSubscriptions();
        startWriter();
    }


    private static final class Restored {
        final String query;
        final String url;

        Restored(String query, String url) {
            this.query = query;
            this.url = url;
        }
    }


    private void restoreSubscriptions() {
        Map<String, Restored> live = new LinkedHashMap<>();
        try (Cursor<Event> cursor = chronicleEngine.queryStreamInRange(
                CONSUMER_QUERY_STREAM, Long.MIN_VALUE, Long.MAX_VALUE)) {
            cursor.open();
            while (cursor.hasNext()) {
                Event event = cursor.next();
                String tag = event.get(0, String.class);
                String query = event.get(1, String.class);
                String operation = event.get(2, String.class);
                String url = event.getNumberOfAttributes() > 3 ? event.get(3, String.class) : "";
                if (CREATE_OPERATION.equals(operation))
                    live.put(tag.toUpperCase(), new Restored(query, url == null ? "" : url));
                else if (REMOVE_OPERATION.equals(operation))
                    live.remove(tag.toUpperCase());
            }
        } catch (IOException | RuntimeException e) {
            log.error("Could not read '{}'; no subscription was restored.", CONSUMER_QUERY_STREAM, e);
            return;
        }
        if (live.isEmpty()) {
            log.info("Nothing to restore: '{}' holds no live subscription.", CONSUMER_QUERY_STREAM);
            return;
        }

        int restored = 0;
        for (Map.Entry<String, Restored> entry : live.entrySet()) {
            String tagU = entry.getKey();
            try {
                // A stored query is not necessarily still buildable: the grammar, a schema or the
                // engine itself may have moved on since it was written. Without this, such a query
                // would leave its half-wired remains behind before the engine serves its first
                // request, and the only trace would be the log line below.
                assertQueryCanBeBuilt(tagU, entry.getValue().query);
                jepcEngine.registerConsumer(tagU, entry.getValue().query);
                QueueingPersistingEventSink sink = new QueueingPersistingEventSink(
                        chronicleEngine, wal, systemTimeSequenceProvider, tagU, outgoing);
                jepcEngine.subscribeToPersistingSink(
                        sink, tagU, entry.getValue().url, jepcEngine.getSchemaOfQuery(tagU));
                resultSinks.put(tagU, sink);
                restored++;
                log.info("Restored subscription '{}' -> '{}'.", tagU, entry.getValue().url);
            } catch (Exception e) {
                log.error("Could not restore subscription '{}'.", tagU, e);
            }
        }
        log.info("Restored {} of {} subscription(s) from '{}'.",
                restored, live.size(), CONSUMER_QUERY_STREAM);
    }

    public synchronized void startWriter() {
        if (writerThread != null && writerThread.isAlive())
            return;
        running = true;
        writerThread = new Thread(this::writerLoop, "queue-based-engine-writer");
        writerThread.setDaemon(true);
        writerThread.start();
        log.info("Started the writer thread.");
    }

    public synchronized void stopWriter() {
        running = false;
        Thread thread = writerThread;
        writerThread = null;
        if (thread != null) {
            try {
                thread.join(SHUTDOWN_WAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (thread.isAlive()) {
                log.warn("Writer thread did not stop within {} ms; interrupting it.", SHUTDOWN_WAIT_MS);
                thread.interrupt();
            }
        }
        try {
            flushQueues();
        } catch (IOException e) {
            log.error("Could not flush the remaining queued entries on shutdown.", e);
        }
    }

    public void awaitApplied() throws IOException {
        requireWriter();
        QueuedEntries incomingBarrier = QueuedEntries.barrier();
        offer(incomingBarrier);
        await(incomingBarrier.getApplied(), "incoming");

        OutgoingQueuedEntry outgoingBarrier = OutgoingQueuedEntry.barrier();
        outgoing.add(outgoingBarrier);
        await(outgoingBarrier.getApplied(), "outgoing");
    }

    // ------------------------------------------------------------------ writer

    private void writerLoop() {
        while (running) {
            try {
                boolean didMetadata = drainMetadataBatch();

                QueuedEntries head = didMetadata
                        ? incoming.poll()
                        : incoming.poll(IDLE_WAIT_MS, TimeUnit.MILLISECONDS);
                if (head != null)
                    drainIncomingBatch(head);

                OutgoingQueuedEntry resultHead;
                while ((resultHead = outgoing.poll()) != null)
                    drainOutgoingBatch(resultHead);

                StorageOperationQueuedEntry readHead;
                while ((readHead = queryQueue.poll()) != null)
                    performStorageOperation(readHead);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException | RuntimeException e) {

                log.error("Error while applying a queued batch.", e);
            }
        }
    }

    private boolean drainMetadataBatch() throws IOException {
        OperationQueuedEntry head = metadata.poll();
        if (head == null)
            return false;

        List<OperationQueuedEntry> drained = new ArrayList<>();
        drained.add(head);
        metadata.drainTo(drained);

        List<OperationQueuedEntry> applied = new ArrayList<>(drained.size());
        List<TransactionWal.Entry> batch = new ArrayList<>(drained.size());

        for (OperationQueuedEntry queued : drained) {
            try {
                performOperation(queued);
            } catch (Exception e) {
                log.warn("Metadata operation {} on '{}' failed.",
                        queued.getOperation(), queued.getTarget(), e);
                queued.getApplied().completeExceptionally(e);
                continue;
            }
            for (BookKeepingRecord record : queued.getRecords()) {
                long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
                batch.add(new TransactionWal.Entry(
                        record.getStreamName(), record.getEvent(), systemTime));
                queued.setAssignedSystemTime(systemTime);
            }
            applied.add(queued);
        }

        try {
            if (!batch.isEmpty()) {
                wal.logBatch(batch);

                for (TransactionWal.Entry entry : batch) {
                    chronicleEngine.pushEventWithSystemTime(
                            entry.getStreamName(), entry.getEvent(), entry.getSystemTime());
                }
            }

            for (OperationQueuedEntry queued : applied)
                afterRecord(queued);
        } catch (IOException | RuntimeException e) {
            for (OperationQueuedEntry queued : applied)
                queued.getApplied().completeExceptionally(e);
            throw e;
        }

        for (OperationQueuedEntry queued : applied)
            queued.getApplied().complete(queued.getAssignedSystemTime());

        appliedMetadataBatches.incrementAndGet();
        appliedMetadata.addAndGet(batch.size());
        if (log.isDebugEnabled())
            log.debug("Applied {} metadata record(s): {}", batch.size(), operationsOf(drained));
        return true;
    }

    private void performOperation(OperationQueuedEntry queued) throws Exception {
        switch (queued.getOperation()) {
            case OperationQueuedEntry.OP_REGISTER_STREAM:
                // Neither engine checks this itself, and registering in JEPC first would leave a
                // half-registered stream behind when ChronicleDB then refuses the name.
                if (chronicleEngine.streamExists(queued.getTarget()) || jepcEngine.streamExists(queued.getTarget()))
                    throw new IllegalArgumentException(
                            "Stream '" + queued.getTarget() + "' is already registered.");
                jepcEngine.registerStream(queued.getTarget(), queued.getSchema());
                chronicleEngine.registerStream(
                        queued.getTarget(), queued.getSchema(), queued.getCompression());
                addContributeRecords(queued, queued.getTarget());
                break;

            case OperationQueuedEntry.OP_REGISTER_CLUSTERED_INDEX:
                for (String streamName : queued.getStreamNames())
                    jepcEngine.registerStream(streamName, queued.getSchema());
                chronicleEngine.registerClusteredIndex(queued.getTarget(), queued.getStreamNames(),
                        queued.getSchema(), queued.getCompression());
                for (int i = 1; i < queued.getStreamNames().size(); i++) {
                    queued.getRecords().add(new BookKeepingRecord(
                            ALL_STREAMS,
                            new SimpleEvent(new Object[]{queued.getStreamNames().get(i),
                                    queued.getSchema().toString(), CREATE_OPERATION},
                                    System.currentTimeMillis())));
                }
                for (String streamName : queued.getStreamNames())
                    addContributeRecords(queued, streamName.toUpperCase());
                break;

            case OperationQueuedEntry.OP_REMOVE_STREAM:
                performRemoveStream(queued);
                break;

            case OperationQueuedEntry.OP_REGISTER_CONSUMER:
                queued.setReturnedTag(jepcEngine.registerConsumer(queued.getTarget(), queued.getQuery()));
                break;

            case OperationQueuedEntry.OP_REMOVE_CONSUMER:
                if (!jepcEngine.queryExists(queued.getTarget()))
                    throw new IllegalArgumentException(
                            "No subscription with tag '" + queued.getTarget() + "' registered.");
                jepcEngine.removeConsumer(queued.getTarget());
                break;

            case OperationQueuedEntry.OP_SUBSCRIBE:
                performSubscribe(queued);
                break;

            case OperationQueuedEntry.OP_ADJUST_TAG:
                performAdjustTag(queued);
                break;

            case OperationQueuedEntry.OP_SET_RESULT_DELEGATE:
                performSetResultDelegate(queued);
                break;

            default:
                break;
        }
    }

    private void performRemoveStream(OperationQueuedEntry queued) throws Exception {
        String name = queued.getTarget();
        if (!jepcEngine.streamExists(name) || !chronicleEngine.streamExists(name))
            throw new IllegalArgumentException("No stream with name: " + name + " registered.");

        for (String tag : jepcEngine.getContributingTagsForStream(name)) {
            if (chronicleEngine.streamExists(contributeStreamName(tag))) {
                queued.getRecords().add(new BookKeepingRecord(
                        contributeStreamName(tag),
                        new SimpleEvent(new Object[]{name.toUpperCase(), REMOVE_OPERATION},
                                System.currentTimeMillis())));
            }
        }
        queued.getRecords().add(new BookKeepingRecord(
                ALL_STREAMS,
                new SimpleEvent(new Object[]{name, "", REMOVE_OPERATION}, System.currentTimeMillis())));

        jepcEngine.removeStream(name);
        chronicleEngine.removeStream(name);
    }

    private void performSubscribe(OperationQueuedEntry queued) throws Exception {
        String tagU = queued.getTarget();

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(queued.getQuery(), this);
        Match match = EPAUtil.findBaseMatch(logicalOperator);
        if (match == null)
            throw new IllegalArgumentException("Query does not contain a MATCH clause.");
        match.setName(tagU);
        if (LogicalOperatorUtil.extractSchemaFromFromClause(logicalOperator) == null)
            throw new IllegalArgumentException("Could not extract a schema from query: " + queued.getQuery());

        if (chronicleEngine.streamExists(tagU) || jepcEngine.streamExists(tagU)
                || jepcEngine.queryExists(tagU))
            throw new IllegalArgumentException("Identification '" + tagU + "' is already taken.");

        // Nothing below this line may run for a query that cannot be built. Registering a
        // consumer is not atomic: it wires the query into the live engine as it goes, and an
        // operator that throws half way leaves a dispatch entry with no callback behind it,
        // which makes every later insert on that schema fail. Build it once in a throwaway
        // engine first - if it cannot be built there, it never reaches the real one.
        assertQueryCanBeBuilt(tagU, queued.getQuery());

        EventSchema queryOutputSchema = logicalOperator.getSchema();

        chronicleEngine.registerStream(tagU, buildPersistSchema(queryOutputSchema));
        registerContributeStream(tagU);

        try {
            String returnedTag = jepcEngine.registerConsumer(tagU, queued.getQuery());
            queued.setReturnedTag(returnedTag);
            queued.getRecords().add(new BookKeepingRecord(
                    CONSUMER_QUERY_STREAM,
                    new SimpleEvent(new Object[]{returnedTag, queued.getQuery(), CREATE_OPERATION,
                            queued.getUrl() == null ? "" : queued.getUrl()},
                            System.currentTimeMillis())));

            for (String stream : jepcEngine.getContributingStreamsForTag(tagU)) {
                queued.getRecords().add(new BookKeepingRecord(
                        contributeStreamName(tagU),
                        new SimpleEvent(new Object[]{stream.toUpperCase(), CREATE_OPERATION},
                                System.currentTimeMillis())));
            }

            QueueingPersistingEventSink sink = new QueueingPersistingEventSink(
                    chronicleEngine, wal, systemTimeSequenceProvider, tagU, outgoing);
            jepcEngine.subscribeToPersistingSink(sink, tagU, queued.getUrl(), queryOutputSchema);
            queued.setSink(sink);
            resultSinks.put(tagU, sink);
        } catch (Exception e) {
            try {
                if (jepcEngine.queryExists(tagU))
                    jepcEngine.removeConsumer(tagU);
                chronicleEngine.removeStream(tagU);
                chronicleEngine.removeStream(contributeStreamName(tagU));
            } catch (Exception rollback) {
                log.warn("Rollback of subscribe '{}' failed.", tagU, rollback);
            }
            throw e;
        }
    }

    private void performAdjustTag(OperationQueuedEntry queued) throws Exception {
        String tagU = queued.getTarget();
        String newQuery = queued.getQuery();

        if (!jepcEngine.queryExists(tagU))
            throw new IllegalArgumentException("No subscription with tag '" + tagU + "' registered.");

        LogicalOperator newLogicalOperator = EPQueryCompiler.compileQuery(newQuery, this);
        Match newMatch = EPAUtil.findBaseMatch(newLogicalOperator);
        if (newMatch == null)
            throw new IllegalArgumentException("Query does not contain a MATCH clause.");
        newMatch.setName(tagU);
        if (LogicalOperatorUtil.extractSchemaFromFromClause(newLogicalOperator) == null)
            throw new IllegalArgumentException("Could not extract a schema from query: " + newQuery);


        assertQueryCanBeBuilt(tagU, newQuery);

        String oldQuery = jepcEngine.getQueries().get(tagU);
        Set<String> oldContributingStreams = new HashSet<>(jepcEngine.getContributingStreamsForTag(tagU));
        Set<String> preservedUrls = jepcEngine.getSubscriberUrls(tagU);

        EventSchema newQueryOutputSchema = newLogicalOperator.getSchema();

        try {
            jepcEngine.removeConsumer(tagU);
            jepcEngine.registerConsumer(tagU, newQuery);
        } catch (Exception e) {
            try {
                chronicleEngine.removeStream(tagU);
            } catch (Exception re) {
                log.warn("Rollback of chronicle stream '{}' failed.", tagU, re);
            }
            throw e;
        }

        Set<String> newContributingStreams = new HashSet<>(jepcEngine.getContributingStreamsForTag(tagU));
        for (String stream : newContributingStreams)
            if (!oldContributingStreams.contains(stream))
                addContributeRecord(queued, tagU, stream, CREATE_OPERATION);
        for (String stream : oldContributingStreams)
            if (!newContributingStreams.contains(stream))
                addContributeRecord(queued, tagU, stream, REMOVE_OPERATION);

        QueueingPersistingEventSink previousSink = resultSinks.get(tagU);
        EventSink preservedDelegate = previousSink == null ? null : previousSink.getDelegate();
        for (String url : preservedUrls) {
            QueueingPersistingEventSink sink = new QueueingPersistingEventSink(
                    chronicleEngine, wal, systemTimeSequenceProvider, tagU, outgoing);
            jepcEngine.subscribeToPersistingSink(sink, tagU, url, newQueryOutputSchema);
            if (preservedDelegate != null)
                sink.setDelegate(preservedDelegate);
            resultSinks.put(tagU, sink);
        }

        if (!chronicleEngine.streamExists(adjustStreamName(tagU)))
            registerAdjustStream(tagU);

        queued.getRecords().add(new BookKeepingRecord(
                adjustStreamName(tagU),
                new SimpleEvent(new Object[]{oldQuery, newQuery}, System.currentTimeMillis())));

        // CONSUMERQUERIES is what a restart replays, so it has to learn the new query too -
        // otherwise a restored subscription would come back with the query it had before the
        // adjustment.
        String url = preservedUrls.isEmpty() ? "" : preservedUrls.iterator().next();
        queued.getRecords().add(new BookKeepingRecord(
                CONSUMER_QUERY_STREAM,
                new SimpleEvent(new Object[]{tagU, newQuery, CREATE_OPERATION, url},
                        System.currentTimeMillis())));

        log.info("Adjusted tag '{}': replaced query.", tagU);
    }

    private void performSetResultDelegate(OperationQueuedEntry queued) {
        QueueingPersistingEventSink sink = resultSinks.get(queued.getTarget());
        if (sink == null)
            throw new IllegalArgumentException(
                    "No subscription with tag '" + queued.getTarget() + "' registered.");
        sink.setDelegate(queued.getDelegate());
    }

    private void addContributeRecord(OperationQueuedEntry queued, String tag, String streamName, String operation) {
        queued.getRecords().add(new BookKeepingRecord(
                contributeStreamName(tag),
                new SimpleEvent(new Object[]{streamName, operation}, System.currentTimeMillis())));
    }

    private void addContributeRecords(OperationQueuedEntry queued, String streamName) {
        for (String tag : jepcEngine.getContributingTagsForStream(streamName)) {
            if (chronicleEngine.streamExists(contributeStreamName(tag))) {
                queued.getRecords().add(new BookKeepingRecord(
                        contributeStreamName(tag),
                        new SimpleEvent(new Object[]{streamName.toUpperCase(), CREATE_OPERATION},
                                System.currentTimeMillis())));
            }
        }
    }

    private void afterRecord(OperationQueuedEntry queued) throws IOException {
        if (OperationQueuedEntry.OP_REMOVE_STREAM.equals(queued.getOperation()))
            wal.forget(queued.getTarget());
    }

    private static String operationsOf(List<OperationQueuedEntry> drained) {
        StringBuilder operations = new StringBuilder();
        for (OperationQueuedEntry queued : drained) {
            if (operations.length() > 0)
                operations.append(", ");
            operations.append(queued.getOperation()).append(" -> ").append(queued.getTarget());
        }
        return operations.toString();
    }

    private void drainIncomingBatch(QueuedEntries head) throws IOException {
        List<QueuedEntries> drained = new ArrayList<>();
        drained.add(head);
        incoming.drainTo(drained, MAX_BATCH_ENTRIES - 1);

        List<TransactionWal.Entry> batch = new ArrayList<>(drained.size());
        List<Boolean> notifyJepc = new ArrayList<>(drained.size());
        try {
            for (QueuedEntries queued : drained) {
                long lastSystemTime = -1L;
                for (Event event : queued.getEvents()) {
                    long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
                    batch.add(new TransactionWal.Entry(queued.getStreamName(), event, systemTime));
                    notifyJepc.add(queued.isNotifyJepc());
                    lastSystemTime = systemTime;
                }
                queued.setAssignedSystemTime(lastSystemTime);
            }

            if (!batch.isEmpty()) {
                wal.logBatch(batch);

                for (int i = 0; i < batch.size(); i++) {
                    TransactionWal.Entry entry = batch.get(i);
                    chronicleEngine.pushEventWithSystemTime(
                            entry.getStreamName(), entry.getEvent(), entry.getSystemTime());
                    if (notifyJepc.get(i))
                        jepcEngine.pushEvent(
                                entry.getStreamName(), toSystemTimeEvent(entry.getEvent(), entry.getSystemTime()));
                }
            }
        } catch (IOException | RuntimeException e) {
            failWaiting(drained, e);
            throw e;
        }

        completeWaiting(drained);
        if (!batch.isEmpty()) {
            appliedBatches.incrementAndGet();
            appliedEvents.addAndGet(batch.size());
            log.debug("Applied {} event(s) from {} queued entr(ies).", batch.size(), drained.size());
        }
    }

    private void drainOutgoingBatch(OutgoingQueuedEntry head) throws IOException {
        List<OutgoingQueuedEntry> drained = new ArrayList<>();
        drained.add(head);
        outgoing.drainTo(drained);

        List<TransactionWal.Entry> batch = new ArrayList<>(drained.size());
        List<OutgoingQueuedEntry> withEntry = new ArrayList<>(drained.size());
        try {
            for (OutgoingQueuedEntry queued : drained) {
                if (queued.getEvent() == null)
                    continue;
                long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
                batch.add(new TransactionWal.Entry(
                        queued.getStreamName(), withSystemTimeInterval(queued.getEvent()), systemTime));
                withEntry.add(queued);
                queued.setAssignedSystemTime(systemTime);
            }

            if (!batch.isEmpty()) {
                wal.logBatch(batch);

                for (int i = 0; i < batch.size(); i++) {
                    TransactionWal.Entry entry = batch.get(i);
                    chronicleEngine.pushEventWithSystemTime(
                            entry.getStreamName(), entry.getEvent(), entry.getSystemTime());
                    withEntry.get(i).getEvent().setSystemTime(entry.getSystemTime());
                }

                for (int i = 0; i < batch.size(); i++) {
                    OutgoingQueuedEntry queued = withEntry.get(i);
                    EventSink delegate = queued.getDelegate();
                    if (delegate != null) {
                        try {
                            delegate.receiveEvent(queued.getEvent());
                        } catch (RuntimeException e) {
                            log.error("Delegate of result stream '{}' failed to accept an event.",
                                    queued.getStreamName(), e);
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            for (OutgoingQueuedEntry queued : drained)
                if (queued.getApplied() != null)
                    queued.getApplied().completeExceptionally(e);
            throw e;
        }

        for (OutgoingQueuedEntry queued : drained)
            if (queued.getApplied() != null)
                queued.getApplied().complete(queued.getAssignedSystemTime());
        if (!batch.isEmpty()) {
            appliedResultBatches.incrementAndGet();
            appliedResults.addAndGet(batch.size());
            log.debug("Applied {} result event(s).", batch.size());
        }
    }

    private void performStorageOperation(StorageOperationQueuedEntry queued) {
        storageOperationRunning = true;
        try {
            switch (queued.getOperation()) {
                case StorageOperationQueuedEntry.OP_VERIFY:
                    queued.getResult().complete(
                            doVerify(queued.getTarget(), queued.getSystemTimeInterval().getLower()));
                    break;

                case StorageOperationQueuedEntry.OP_QUERY:
                    queued.getResult().complete(doQuery(queued.getQuery(),
                            queued.getSystemTimeInterval().getLower(),
                            queued.getSystemTimeInterval().getUpper()));
                    break;

                case StorageOperationQueuedEntry.OP_WHAT_IF:
                    queued.getResult().complete(
                            doWhatIf(queued.getQuery(), queued.getSystemTimeInterval()));
                    break;

                case StorageOperationQueuedEntry.OP_SCHEMA:
                    queued.getResult().complete(chronicleEngine.getSchema(queued.getTarget()));
                    break;

                case StorageOperationQueuedEntry.OP_EVENT_COUNT:
                    queued.getResult().complete(
                            chronicleEngine.getStreamInfo(queued.getTarget().toUpperCase()).getEventCount());
                    break;

                default:
                    queued.getResult().completeExceptionally(new IllegalArgumentException(
                            "Unknown storage operation: " + queued.getOperation()));
                    break;
            }
        } catch (Exception e) {
            queued.getResult().completeExceptionally(e);
        } finally {
            storageOperationRunning = false;
            appliedStorageOperations.incrementAndGet();
        }
    }

    private void flushQueues() throws IOException {
        while (drainMetadataBatch()) {
            // metadata first, exactly as the writer would have done it
        }

        QueuedEntries head;
        while ((head = incoming.poll()) != null)
            drainIncomingBatch(head);

        OutgoingQueuedEntry resultHead;
        while ((resultHead = outgoing.poll()) != null)
            drainOutgoingBatch(resultHead);

        StorageOperationQueuedEntry readHead;
        while ((readHead = queryQueue.poll()) != null)
            performStorageOperation(readHead);
    }

    private static void completeWaiting(List<QueuedEntries> drained) {
        for (QueuedEntries queued : drained) {
            CompletableFuture<Long> applied = queued.getApplied();
            if (applied != null)
                applied.complete(queued.getAssignedSystemTime());
        }
    }

    private static void failWaiting(List<QueuedEntries> drained, Throwable cause) {
        for (QueuedEntries queued : drained) {
            CompletableFuture<Long> applied = queued.getApplied();
            if (applied != null)
                applied.completeExceptionally(cause);
        }
    }

    private static SimpleEvent withSystemTimeInterval(Event event) {
        Object[] payload = new Object[event.getNumberOfAttributes() + 2];
        for (int i = 0; i < event.getNumberOfAttributes(); i++) {
            payload[i] = event.get(i);
        }
        payload[payload.length - 2] = event.getStartingSystemTime();
        payload[payload.length - 1] = event.getEndingSystemTime();
        return new SimpleEvent(payload, event.getT1(), event.getT2());
    }

    // ------------------------------------------------------------- queue access

    private void requireWriter() {
        if (!running)
            throw new IllegalStateException("The writer thread is not running; call startWriter() first.");
    }

    private void offer(QueuedEntries entry) {
        requireWriter();
        if (Thread.currentThread() == writerThread) {
            incoming.add(entry);
            return;
        }
        try {
            incoming.put(entry);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Interrupted while queueing events for '" + entry.getStreamName() + "'.", e);
        }
    }

    private void enqueue(String streamName, List<Event> events, boolean notifyJepc) {
        offer(new QueuedEntries(streamName, events, notifyJepc));
    }


    private long submit(OperationQueuedEntry entry) throws IOException {
        requireWriter();
        metadata.add(entry);
        await(entry.getApplied(), entry.getOperation() + " on '" + entry.getTarget() + "'");
        return entry.getAssignedSystemTime();
    }


    @SuppressWarnings("unchecked")
    private <T> T submitStorage(StorageOperationQueuedEntry entry) throws IOException {
        if (!running || Thread.currentThread() == writerThread)
            performStorageOperation(entry);
        else
            queryQueue.add(entry);
        return (T) await(entry.getResult(),
                entry.getOperation() + (entry.getTarget() == null ? "" : " on '" + entry.getTarget() + "'"));
    }

    private long appliedRecords() {
        return appliedMetadata.get() + appliedEvents.get() + appliedResults.get()
                + appliedStorageOperations.get();
    }

    private <T> T await(CompletableFuture<T> applied, String what) throws IOException {
        long seen = appliedRecords();
        while (true) {
            try {
                return applied.get(APPLY_WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                long progress = appliedRecords();
                if (progress == seen && !storageOperationRunning)
                    throw new IOException("The writer applied nothing for " + APPLY_WAIT_MS
                            + " ms while waiting for '" + what + "'.", e);
                seen = progress;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for '" + what + "' to be applied.", e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException)
                    throw (RuntimeException) cause;
                throw new IOException("Could not apply '" + what + "'.", cause);
            }
        }
    }

    // ------------------------------------------------------------------- events

    public void pushEvent(String streamName, Event event) {
        enqueue(streamName, Collections.singletonList(event), true);
    }

    public void pushBatch(String streamName, List<Event> events) {
        enqueue(streamName, events, true);
    }

    public void singleThreadedBatchInsert(List<String> streamNames, List<Event> events) throws IOException {
        if (streamNames.size() != events.size())
            throw new IllegalArgumentException("Got " + streamNames.size() + " stream name(s) for " + events.size() + " event(s).");
        requireWriter();

        int i = 0;
        while (i < events.size()) {
            String streamName = streamNames.get(i);
            List<Event> run = new ArrayList<>();
            while (i < events.size() && streamNames.get(i).equals(streamName)) {
                run.add(events.get(i));
                i++;
            }
            offer(new QueuedEntries(streamName, run, true));
        }
    }

    // --------------------------------------------------------------- operations

    public void registerStream(String name, EventSchema schema) throws EPException, IOException {
        registerStream(name, schema, Compression.LZ4);
    }

    public void registerStream(String name, EventSchema schema, Compression compression) throws EPException, IOException {
        submit(OperationQueuedEntry.registerStream(
                ALL_STREAMS,
                new SimpleEvent(new Object[]{name, schema.toString(), CREATE_OPERATION}, System.currentTimeMillis()),
                name, schema, compression));
        log.info("Registered stream '{}' with compression={} in both engines.", name, compression);
    }

    public void registerClusteredIndex(String indexName, List<String> streamNames, EventSchema schema) throws IOException {
        registerClusteredIndex(indexName, streamNames, schema, Compression.LZ4);
    }

    public void registerClusteredIndex(String indexName, List<String> streamNames, EventSchema schema, Compression compression) throws IOException {
        submit(OperationQueuedEntry.registerClusteredIndex(
                ALL_STREAMS,
                new SimpleEvent(new Object[]{streamNames.get(0), schema.toString(), CREATE_OPERATION},
                        System.currentTimeMillis()),
                indexName, streamNames, schema, compression));
        log.info("Registered clustered index '{}' for streams {} with compression={} in both engines.", indexName, streamNames, compression);
    }

    public void removeStream(String name) throws NoSuchStreamException, IOException {
        awaitApplied();
        submit(OperationQueuedEntry.removeStream(name));
    }

    public void subscribe(String tag, String query, String url) throws EPException, IOException {
        submit(OperationQueuedEntry.subscribe(tag.toUpperCase(), query, url));
        log.info("Subscribed consumer '{}' with URL '{}'.", tag.toUpperCase(), url);
    }

    public void setResultDelegate(String tag, EventSink delegate) {
        try {
            submit(OperationQueuedEntry.setResultDelegate(tag.toUpperCase(), delegate));
        } catch (IOException e) {
            throw new IllegalStateException("Could not set the result delegate of '" + tag + "'.", e);
        }
    }

    public void unsubscribe(String tag) throws Exception {
        String tagU = tag.toUpperCase();
        long systemTime = submit(OperationQueuedEntry.removeConsumer(
                CONSUMER_QUERY_STREAM,
                new SimpleEvent(new Object[]{tagU, "", REMOVE_OPERATION, ""}, System.currentTimeMillis()),
                tagU));
        log.info("Unsubscribed consumer '{}' and persisted REMOVE to '{}' at systemTime={}.", tagU, CONSUMER_QUERY_STREAM, systemTime);
    }

    public void adjustTag(String tag, String newQuery) throws Exception {
        submit(OperationQueuedEntry.adjustTag(tag.toUpperCase(), newQuery));
    }

    private void registerConsumer(String tag, String consumerQuery) throws IOException, EPException {
        OperationQueuedEntry entry = OperationQueuedEntry.registerConsumer(
                CONSUMER_QUERY_STREAM,
                new SimpleEvent(new Object[]{tag, consumerQuery, CREATE_OPERATION, ""}, System.currentTimeMillis()),
                tag, consumerQuery);
        long systemTime = submit(entry);
        log.info("Registered consumer '{}' and persisted to '{}' at systemTime={}.",
                entry.getReturnedTag(), CONSUMER_QUERY_STREAM, systemTime);
    }

    private static String contributeStreamName(String tag) {
        return CONTRIBUTE_QUERY + tag.toUpperCase();
    }

    private static String adjustStreamName(String tag) {
        return ADJUST_QUERY + tag.toUpperCase();
    }

    /**
     * Builds the query once in a throwaway engine, purely to find out whether it can be built.
     *
     * The provider and bridge are created here and discarded here, so nothing it does can reach
     * the live engine; the query text is recompiled from scratch rather than reusing the caller's
     * operator tree, so a mutating compile cannot affect what the caller goes on to register.
     *
     * @throws IllegalArgumentException if the query cannot be built, carrying the real reason.
     */
    private void assertQueryCanBeBuilt(String tagU, String queryText) {
        EPA epa;
        try {
            LogicalOperator probe = EPQueryCompiler.compileQuery(queryText, this);
            Match probeMatch = EPAUtil.findBaseMatch(probe);
            if (probeMatch == null)
                throw new IllegalArgumentException("Query does not contain a MATCH clause.");
            probeMatch.setName(tagU);
            epa = new QueryCompiler().compile(probe);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    "Query for '" + tagU + "' cannot be compiled: " + e.getMessage(), e);
        }

        EPProvider probeProvider = new DefaultEPProvider(new NativeBridge());
        try {
            probeProvider.registerExternalStream(tagU, EPAUtil.findBaseMatch(
                    EPQueryCompiler.compileQuery(queryText, this)).getSchema());
            probeProvider.createQuery("validate", epa);
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Query for '" + tagU + "' cannot be built: " + e.getMessage(), e);
        } finally {
            // destroy() can itself throw once a build failed part way (it finds operators whose
            // reference counts were never unwound). That must not replace the real reason above.
            try {
                probeProvider.destroy(false);
            } catch (RuntimeException e) {
                log.debug("Discarding the validation provider for '{}' failed: {}", tagU, e.toString());
            }
        }
    }

    private void registerContributeStream(String tagU) throws IOException {
        String streamName = contributeStreamName(tagU);
        if (chronicleEngine.clusteredIndexExists(CONTRIBUTE_INDEX)) {
            chronicleEngine.addStreamToClusteredIndex(CONTRIBUTE_INDEX, streamName);
        } else {
            chronicleEngine.registerClusteredIndex(CONTRIBUTE_INDEX, Collections.singletonList(streamName), CONTRIBUTE_QUERY_SCHEMA);
        }
    }

    private void registerAdjustStream(String tagU) throws IOException {
        String streamName = adjustStreamName(tagU);
        if (chronicleEngine.clusteredIndexExists(ADJUST_INDEX)) {
            chronicleEngine.addStreamToClusteredIndex(ADJUST_INDEX, streamName);
        } else {
            chronicleEngine.registerClusteredIndex(ADJUST_INDEX, Collections.singletonList(streamName), ADJUST_QUERY_SCHEMA);
        }
    }

    // -------------------------------------------------------------------- reads

    public VerifyResponse verify(String tag, long systemTime) throws IOException {
        awaitApplied();
        return submitStorage(StorageOperationQueuedEntry.verify(tag.toUpperCase(), systemTime));
    }

    public TransactionEngine.QueryResult query(String queryString, long systemTimeStart, long systemTimeEnd)
            throws IOException, EPException {
        if (systemTimeStart > systemTimeEnd)
            throw new IllegalArgumentException(
                    "Empty system time interval: [" + systemTimeStart + ", " + systemTimeEnd + "].");
        return submitStorage(StorageOperationQueuedEntry.query(
                queryString, new Range<>(systemTimeStart, systemTimeEnd, true, true)));
    }

    public List<Event> whatIf(String queryString, Range<Long> systemTimeInterval) throws IOException, EPException {
        return submitStorage(StorageOperationQueuedEntry.whatIf(queryString, systemTimeInterval));
    }


    private VerifyResponse doVerify(String tagU, long systemTime) throws IOException {
        Event event;
        try (Cursor<Event> cur = chronicleEngine.queryStreamInRange(tagU, systemTime, systemTime)) {
            cur.open();
            event = cur.hasNext() ? cur.next() : null;
        }
        if (event == null)
            throw new IllegalArgumentException("Mismatch in tag and system time.");
        int numAttributes = event.getNumberOfAttributes();
        long systemTimeStart = event.get(numAttributes - 2, Long.class);
        long systemTimeEnd = event.get(numAttributes - 1, Long.class);

        Set<String> contributingStreams = resolveContributingStreams(tagU, systemTimeStart, systemTimeEnd);

        String query = jepcEngine.getQueries().get(tagU);
        LogicalOperator operator = EPQueryCompiler.compileQuery(query, this);

        QueryCompiler queryCompiler = new QueryCompiler();
        EPA epa = queryCompiler.compile(operator);

        Match baseMatch = EPAUtil.findBaseMatch(operator);
        EventSchema matchSchema = baseMatch != null ? baseMatch.getSchema() : jepcEngine.getEventSchemaOfTag(tagU);

        Filter filter = EPAUtil.getFilterOfEPA(epa);
        Expression expression;
        if (filter == null || !isFilterCompatibleWithSchema(filter, matchSchema)) {
            expression = new True();
        } else {
            expression = filter.getCondition();
        }
        ATree aTree = new ATree(matchSchema);
        aTree.insert(expression, tagU);

        List<VerifyResponse.StreamEntry> entries = new ArrayList<>();
        for (String stream : contributingStreams) {
            EventSchema schema = chronicleEngine.getSchema(stream);
            EventSchemaMatchMaker.PermuteAndProject permuteAndProject = jepcEngine.extractPermuteAndProject(schema, matchSchema);
            List<Event> matching = new ArrayList<>();
            Cursor<Event> cCur = chronicleEngine.queryStreamInRange(stream, systemTimeStart, systemTimeEnd);
            try (FilterCursor<Event> filterCursor = new FilterCursor<>(cCur,
                    e -> aTree.matchFast(permuteAndProject.permuteAndProject(e)).hasNext())) {
                filterCursor.open();
                while (filterCursor.hasNext())
                    matching.add(filterCursor.next());
            }
            if (!matching.isEmpty()) {
                entries.add(new VerifyResponse.StreamEntry(
                        stream, matching, schema));
            }
        }
        return new VerifyResponse(entries);
    }

    private TransactionEngine.QueryResult doQuery(String queryString, long systemTimeStart, long systemTimeEnd)
            throws IOException, EPException {

        LogicalOperator operator = EPQueryCompiler.compileQuery(queryString, this);
        EPA epa = new QueryCompiler().compile(operator);

        Set<String> sourceNames = new LinkedHashSet<>();
        collectStreamNames(epa, sourceNames);
        if (sourceNames.isEmpty())
            throw new IllegalArgumentException("Query does not reference any stream: " + queryString);
        if (sourceNames.size() > 1)
            throw new IllegalArgumentException("Found more than one stream name: Joins are currently not implemented.");
        for (String name : sourceNames) {
            if (!chronicleEngine.streamExists(name))
                throw new IllegalArgumentException("No such stream: '" + name + "'.");
        }

        EPProvider epProvider = new DefaultEPProvider(new NativeBridge());
        CollectingSink sink = new CollectingSink();
        EventSchema outputSchema;
        String name = sourceNames.stream().findFirst().get();
        try {
            ExternalStreamHandle handle =
                    epProvider.registerExternalStream(name, chronicleEngine.getSchema(name));

            QueryHandle queryHandle = epProvider.createQuery("adHocQuery", epa);
            epProvider.registerSink(queryHandle, sink);
            outputSchema = queryHandle.getOutputSchema();

            try (Cursor<Event> raw =
                         chronicleEngine.queryStreamInRange(name, systemTimeStart, systemTimeEnd)) {
                raw.open();
                while (raw.hasNext())
                    handle.pushEvent(raw.next());
            }
        } finally {
            epProvider.destroy(false);
        }

        log.info("Ad-hoc query over [{}, {}] scanned {} and produced {} event(s).",
                systemTimeStart, systemTimeEnd, sourceNames, sink.getEvents().size());

        return new TransactionEngine.QueryResult(sink.getEvents(), outputSchema);
    }

    private List<Event> doWhatIf(String queryString, Range<Long> systemTimeInterval) throws IOException, EPException {
        LogicalOperator operator = EPQueryCompiler.compileQuery(queryString, this);

        Match baseMatch = EPAUtil.findBaseMatch(operator);
        if (baseMatch == null)
            throw new IllegalArgumentException("Query does not contain a MATCH clause.");
        String matchStreamName = baseMatch.getName().toUpperCase();
        baseMatch.setName(matchStreamName);
        EventSchema matchSchema = baseMatch.getSchema();

        EPA epa = new QueryCompiler().compile(operator);

        List<EventSchemaMatchMaker.PermuteAndProject> contributions = jepcEngine.matchSchema(matchSchema);
        if (contributions.isEmpty())
            return Collections.emptyList();

        List<Cursor<Event>> perStreamCursors = new ArrayList<>();
        for (EventSchemaMatchMaker.PermuteAndProject contribution : contributions) {
            Cursor<Event> raw = chronicleEngine.queryStreamInRange(
                    contribution.getStream(), systemTimeInterval.getLower(), systemTimeInterval.getUpper());
            perStreamCursors.add(new MapperCursor<>(raw, contribution::permuteAndProject));
        }

        EPProvider epProvider = new DefaultEPProvider(new NativeBridge());
        try {
            ExternalStreamHandle matchHandle = epProvider.registerExternalStream(matchStreamName, matchSchema);

            CollectingSink sink = new CollectingSink();
            QueryHandle queryHandle = epProvider.createQuery("whatIf", epa);
            epProvider.registerSink(queryHandle, sink);

            try (Cursor<Event> merged = new PriorityPeekCursor<>(
                    perStreamCursors, Comparator.comparingLong(Event::getStartingSystemTime))) {
                merged.open();
                while (merged.hasNext()) {
                    matchHandle.pushEvent(merged.next());
                }
            }
            return sink.getEvents();
        } catch (Exception e) {
            throw new QueryParseException("Something went wrong in what-if. Maybe check syntax!");
        } finally {
            epProvider.destroy(false);
        }
    }

    private static boolean isFilterCompatibleWithSchema(Filter filter, EventSchema schema) {
        try {
            java.util.Set<String> vars = collectVariables(filter.getCondition());
            for (String var : vars) {
                boolean found = false;
                for (int i = 0; i < schema.getNumAttributes(); i++) {
                    if (schema.getAttribute(i).getName().equalsIgnoreCase(var)) {
                        found = true;
                        break;
                    }
                }
                if (!found) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static java.util.Set<String> collectVariables(Expression expr) {
        java.util.Set<String> vars = new java.util.HashSet<>();
        collectVariablesRec(expr, vars);
        return vars;
    }

    private static void collectVariablesRec(Expression expr, java.util.Set<String> vars) {
        if (expr == null) return;
        if (expr instanceof de.umr.expressions.definition.atomic.Variable) {
            vars.add(((de.umr.expressions.definition.atomic.Variable) expr).getName());
            return;
        }
        for (Expression child : expr.getChildExpressions()) {
            collectVariablesRec(child, vars);
        }
    }

    private static void collectStreamNames(EPA epa, Set<String> out) {
        if (epa == null)
            return;
        if (epa instanceof de.umr.jepc.v2.api.epa.Stream) {
            out.add(((de.umr.jepc.v2.api.epa.Stream) epa).getName().toUpperCase());
            return;
        }
        for (EPA input : epa.getInputEPAs())
            collectStreamNames(input, out);
    }

    private Set<String> resolveContributingStreams(String tag, long systemTimeStart, long systemTimeEnd) throws IOException {
        Cursor<Event> contributeCur = chronicleEngine.queryStreamInRange(
                contributeStreamName(tag), Long.MIN_VALUE, systemTimeEnd);
        contributeCur.open();

        Set<String> streams = new HashSet<>();

        while (contributeCur.hasNext()) {
            Event e = contributeCur.next();
            String streamName = e.get(0, String.class);
            String operation = e.get(1, String.class);
            long sysTime = e.getStartingSystemTime();

            if (CREATE_OPERATION.compareTo(operation) == 0) {
                if (sysTime <= systemTimeEnd)
                    streams.add(streamName);
            } else if (REMOVE_OPERATION.compareTo(operation) == 0) {
                if (sysTime < systemTimeStart) {
                    streams.remove(streamName);
                }
            }
        }
        return streams;
    }

    // ------------------------------------------------------------------ lookups

    public long getEventCount(String streamName) throws IOException {
        return submitStorage(StorageOperationQueuedEntry.eventCount(streamName));
    }

    @Override
    public EventSchema getSchema(String s) throws IllegalArgumentException {
        try {
            return submitStorage(StorageOperationQueuedEntry.schema(s));
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the schema of '" + s + "'.", e);
        }
    }

    public Optional<TimeWindowStatistics> getTimeWindowStatistics(String tag) throws NoSuchQueryException {
        return jepcEngine.getTimeWindowStatistics(tag);
    }

    public long getQueryIndexEvaluated() {
        return jepcEngine.getQueryIndexEvaluated();
    }

    public long getQueryIndexConsidered() {
        return jepcEngine.getQueryIndexConsidered();
    }

    private static EventSchema buildPersistSchema(EventSchema eventSchema) {
        Attribute[] attributes = new Attribute[eventSchema.getNumAttributes() + 2];
        for (int i = 0; i < eventSchema.getNumAttributes(); i++) {
            attributes[i] = eventSchema.getAttribute(i).copy();
        }
        attributes[attributes.length - 2] = new Attribute(SYSTEM_TIME_START, Attribute.DataType.LONG);
        attributes[attributes.length - 1] = new Attribute(SYSTEM_TIME_END, Attribute.DataType.LONG);
        return new EventSchema(attributes);
    }

    private static SystemTimeEvent toSystemTimeEvent(Event event, long systemTime) {
        Object[] payload = new Object[event.getNumberOfAttributes()];
        for (int i = 0; i < payload.length; i++) {
            payload[i] = event.get(i);
        }
        return new SystemTimeEvent(payload, event.getT1(), event.getT2(), systemTime);
    }

    @Override
    public void close() throws Exception {
        Exception firstException = null;

        stopWriter();

        try {
            jepcEngine.close();
        } catch (Exception e) {
            firstException = e;
            log.error("Error closing JEPCEngine.", e);
        }

        boolean chronicleClosed = false;
        try {
            chronicleEngine.close();
            chronicleClosed = true;
        } catch (Exception e) {
            if (firstException == null) firstException = e;
            else firstException.addSuppressed(e);
            log.error("Error closing ChronicleEngine.", e);
        }

        try {
            if (chronicleClosed) wal.discard();
            wal.close();
        } catch (Exception e) {
            if (firstException == null) firstException = e;
            else firstException.addSuppressed(e);
            log.error("Error closing the transaction WAL.", e);
        }

        long seq = systemTimeSequenceProvider.getLastSystemTimeSequence();
        Files.write(basePath.resolve(TXID_FILE_NAME), String.valueOf(seq).getBytes(StandardCharsets.UTF_8));
        log.info("Persisted systemTimeSequence={} to '{}'.", seq, basePath.resolve(TXID_FILE_NAME));

        if (firstException != null) throw firstException;
    }

    /** Puts every result event on the outgoing queue instead of writing it itself. */
    public static class QueueingPersistingEventSink extends TransactionEngine.SingleThreadedPersistingEventSink {

        private final String resultStreamName;
        private final Queue<OutgoingQueuedEntry> outgoing;

        public QueueingPersistingEventSink(
                ChronicleEngine chronicleEngine,
                TransactionWal wal,
                SystemTimeSequenceProvider systemTimeSequenceProvider,
                String streamName,
                Queue<OutgoingQueuedEntry> outgoing) {
            super(chronicleEngine, wal, systemTimeSequenceProvider, streamName);
            this.resultStreamName = streamName;
            this.outgoing = outgoing;
        }

        @Override
        public void receiveEvent(Event event) {
            outgoing.add(new OutgoingQueuedEntry(resultStreamName, event, getDelegate()));
        }
    }
}

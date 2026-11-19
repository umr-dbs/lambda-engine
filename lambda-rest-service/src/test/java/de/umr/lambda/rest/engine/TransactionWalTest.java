package de.umr.lambda.rest.engine;

import de.umr.chronicledb.event.store.event.SystemTimeEvent;
import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Verifies that the {@link TransactionEngine} write-ahead-logs everything it hands to the
 * {@link ChronicleEngine}: single events and metadata writes one by one, and a
 * {@link TransactionEngine#batchInsert(List, List) batch} as one durable unit — each record tagged
 * with the WAL stream id assigned to its stream.
 */
public class TransactionWalTest {

    private static final Path CHRONICLE_DIR = Paths.get("./testDirWal/chronicle");
    private static final Path JEPC_DIR = Paths.get("./testDirWal/jepc");
    private static final Path TRANSACTION_DIR = Paths.get("./testDirWal/transaction");
    private static final Path ROOT_DIR = Paths.get("./testDirWal");

    private static final EventSchema SCHEMA = new EventSchema(
            new Attribute("a1", Attribute.DataType.INTEGER)
    );

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private TransactionEngine engine;

    @Before
    public void setup() throws IOException, EPException {
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
        chronicleEngine = new ChronicleEngine(CHRONICLE_DIR);
        jepcEngine = new JEPCEngine(JEPC_DIR);
        engine = new TransactionEngine(TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);
    }

    @After
    public void teardown() throws Exception {
        engine.close();
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
    }

    /** One replayed record: the stream id it was logged under, its system time and its payload. */
    private static final class Record {
        final long streamId;
        final long systemTime;
        final SystemTimeEvent event;

        Record(long streamId, SystemTimeEvent event) {
            this.streamId = streamId;
            this.systemTime = event.getSystemTime();
            this.event = event;
        }

        /** The {@code a1} attribute — only meaningful for records of a {@link #SCHEMA} stream. */
        int a1() {
            return event.get(0, Integer.class);
        }
    }

    /** Everything logged so far, flushed to disk and read back in append order. */
    private List<Record> replay() throws IOException {
        engine.getWal().checkpoint();
        List<Record> records = new ArrayList<>();
        engine.getWal().replay((streamId, event) -> records.add(new Record(streamId, event)));
        return records;
    }

    /** The records logged for one stream, in append order. */
    private List<Record> replay(String streamName) throws IOException {
        long streamId = engine.getWal().getStreamId(streamName);
        List<Record> records = new ArrayList<>();
        for (Record record : replay()) {
            if (record.streamId == streamId)
                records.add(record);
        }
        return records;
    }

    @Test
    public void testPushedEventsAreLoggedInOrderWithTheirSystemTime() throws Exception {
        engine.registerStream("S", SCHEMA);
        engine.pushEvent("S", new SimpleEvent(new Object[]{1}, 10L));
        engine.pushEvent("S", new SimpleEvent(new Object[]{2}, 20L));

        List<Record> logged = replay("S");
        Assert.assertEquals(2, logged.size());
        Assert.assertEquals(1, logged.get(0).a1());
        Assert.assertEquals(2, logged.get(1).a1());
        Assert.assertTrue("system times must be logged in increasing order",
                logged.get(0).systemTime < logged.get(1).systemTime);
    }

    @Test
    public void testBatchInsertLogsTheWholeBatchInOrder() throws Exception {
        engine.registerStream("S", SCHEMA);
        engine.registerStream("T", SCHEMA);

        List<Event> events = Arrays.asList(
                new SimpleEvent(new Object[]{1}, 10L),
                new SimpleEvent(new Object[]{2}, 20L),
                new SimpleEvent(new Object[]{3}, 30L));
        engine.batchInsert(Arrays.asList("S", "T", "S"), events);

        long idS = engine.getWal().getStreamId("S");
        long idT = engine.getWal().getStreamId("T");

        List<Record> logged = new ArrayList<>();
        for (Record record : replay()) {
            if (record.streamId == idS || record.streamId == idT)
                logged.add(record);
        }

        Assert.assertEquals(3, logged.size());
        Assert.assertEquals(idS, logged.get(0).streamId);
        Assert.assertEquals(idT, logged.get(1).streamId);
        Assert.assertEquals(idS, logged.get(2).streamId);
        Assert.assertEquals(1, logged.get(0).a1());
        Assert.assertEquals(2, logged.get(1).a1());
        Assert.assertEquals(3, logged.get(2).a1());
    }

    @Test
    public void testBatchInsertAppliesTheBatchToBothEngines() throws Exception {
        engine.registerStream("S", SCHEMA);
        engine.registerStream("T", SCHEMA);

        engine.batchInsert(Arrays.asList("S", "T", "S"), Arrays.asList(
                new SimpleEvent(new Object[]{1}, 10L),
                new SimpleEvent(new Object[]{2}, 20L),
                new SimpleEvent(new Object[]{3}, 30L)));

        Assert.assertEquals(2, engine.getEventCount("S"));
        Assert.assertEquals(1, engine.getEventCount("T"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testBatchInsertRejectsMismatchedListSizes() throws Exception {
        engine.registerStream("S", SCHEMA);
        engine.batchInsert(Arrays.asList("S", "S"),
                Collections.singletonList(new SimpleEvent(new Object[]{1}, 10L)));
    }

    @Test
    public void testMetadataWriteIsLoggedOneByOne() throws Exception {
        // registerStream appends a single CREATE event to ALLSTREAMS - a metadata write that does not
        // come in batches and therefore has to be logged on its own.
        engine.registerStream("S", SCHEMA);

        long allStreamsId = engine.getWal().getStreamId(TransactionEngine.ALL_STREAMS);
        int allStreamsRecords = 0;
        for (Record record : replay()) {
            if (record.streamId == allStreamsId)
                allStreamsRecords++;
        }
        Assert.assertEquals(1, allStreamsRecords);
    }

    @Test
    public void testStreamIdsAreDistinctAndPersisted() throws Exception {
        engine.registerStream("S", SCHEMA);
        engine.registerStream("T", SCHEMA);
        engine.pushEvent("S", new SimpleEvent(new Object[]{1}, 10L));
        engine.pushEvent("T", new SimpleEvent(new Object[]{2}, 20L));

        Map<String, Long> ids = engine.getWal().getStreamIds();
        Assert.assertNotEquals(ids.get("S"), ids.get("T"));
        Assert.assertEquals("every id must be handed out exactly once",
                ids.size(), new java.util.HashSet<>(ids.values()).size());
        Assert.assertTrue("the mapping must survive a restart",
                java.nio.file.Files.exists(TRANSACTION_DIR.resolve("streamids.json")));
    }

    @Test
    public void testStreamIdsSurviveAReopen() throws Exception {
        engine.registerStream("S", SCHEMA);
        engine.pushEvent("S", new SimpleEvent(new Object[]{1}, 10L));
        long idBefore = engine.getWal().getStreamId("S");

        engine.close();
        chronicleEngine = new ChronicleEngine(CHRONICLE_DIR);
        jepcEngine = new JEPCEngine(JEPC_DIR);
        engine = new TransactionEngine(TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);

        Assert.assertEquals(idBefore, (long) engine.getWal().getStreamId("S"));
    }
}

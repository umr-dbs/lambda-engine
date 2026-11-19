package de.umr.lambda.rest.engine;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.jepc.v2.api.provider.EventSink;
import de.umr.lambda.rest.controller.common.response.VerifyResponse;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Adversarial counterpart to {@link QueueBasedTransactionalEngineTest}: batches larger than the
 * drain bound, failures on the asynchronous path, restarts, contention, and operations that race
 * with the writer.
 */
public class QueueBasedTransactionalEngineStressTest {

    private static final Path ROOT_DIR = Paths.get("./testDirQueueStress");
    private static final Path CHRONICLE_DIR = ROOT_DIR.resolve("chronicle");
    private static final Path JEPC_DIR = ROOT_DIR.resolve("jepc");
    private static final Path TRANSACTION_DIR = ROOT_DIR.resolve("transaction");

    private static final String UNUSED_URL = "http://localhost:1/unused/";

    private static final EventSchema SCHEMA_READING = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_TEXT = new EventSchema(
            new Attribute("text", Attribute.DataType.STRING)
    );

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private QueueBasedTransactionalEngine engine;
    private boolean closedByTest;

    @Before
    public void setup() throws IOException, EPException {
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
        open();
    }

    @After
    public void teardown() throws Exception {
        if (!closedByTest)
            engine.close();
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
    }

    private void open() throws IOException, EPException {
        chronicleEngine = new ChronicleEngine(CHRONICLE_DIR);
        jepcEngine = new JEPCEngine(JEPC_DIR);
        engine = new QueueBasedTransactionalEngine(TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);
        closedByTest = false;
    }

    private void closeEngine() throws Exception {
        engine.close();
        closedByTest = true;
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private static final class Collector implements EventSink {
        private final List<Event> events = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void receiveEvent(Event event) {
            events.add(event);
        }

        int size() {
            return events.size();
        }
    }

    private Collector subscribeCollecting(String tag, String query) throws Exception {
        engine.subscribe(tag, query, UNUSED_URL + tag.toLowerCase());
        Collector collector = new Collector();
        engine.setResultDelegate(tag, collector);
        return collector;
    }

    private List<Event> stored(String streamName) throws IOException {
        List<Event> events = new ArrayList<>();
        try (Cursor<Event> cursor = chronicleEngine.queryStreamInRange(
                streamName.toUpperCase(), Long.MIN_VALUE, Long.MAX_VALUE)) {
            cursor.open();
            while (cursor.hasNext())
                events.add(cursor.next());
        }
        return events;
    }

    private static List<Long> systemTimesOf(List<Event> events) {
        List<Long> times = new ArrayList<>(events.size());
        for (Event event : events)
            times.add(event.getStartingSystemTime());
        return times;
    }

    private static void assertStrictlyIncreasing(String message, List<Long> values) {
        for (int i = 1; i < values.size(); i++)
            Assert.assertTrue(message + " at index " + i + ": "
                    + values.get(i - 1) + " -> " + values.get(i), values.get(i) > values.get(i - 1));
    }

    private void push(String streamName, Object[] payload, long time) {
        engine.pushEvent(streamName, new SimpleEvent(payload, time));
    }


    @Test
    public void moreEntriesThanTheDrainBoundAreAllApplied() throws Exception {
        engine.registerStream("MANY", SCHEMA_READING);

        int count = 10_000;
        for (int i = 0; i < count; i++)
            push("MANY", new Object[]{i}, 1L);
        engine.awaitApplied();

        List<Event> events = stored("MANY");
        Assert.assertEquals("the drain bound may limit a batch, never the total", count, events.size());
        assertStrictlyIncreasing("order must survive batching", systemTimesOf(events));
        for (int i = 0; i < count; i++)
            Assert.assertEquals(i, ((Number) events.get(i).get(0)).intValue());
    }

    @Test
    public void oneEntryHoldingMoreEventsThanTheDrainBoundIsAppliedCompletely() throws Exception {
        engine.registerStream("ONE_BIG", SCHEMA_READING);

        int count = 10_000;
        List<Event> batch = new ArrayList<>(count);
        for (int i = 0; i < count; i++)
            batch.add(new SimpleEvent(new Object[]{i}, 1L));
        engine.pushBatch("ONE_BIG", batch);
        engine.awaitApplied();

        List<Event> events = stored("ONE_BIG");
        Assert.assertEquals("the bound counts entries, not the events inside one", count, events.size());
        assertStrictlyIncreasing("one entry must stay in order", systemTimesOf(events));
    }

    @Test
    public void aMixOfSingleEventsAndLargeBatchesKeepsOneGlobalOrder() throws Exception {
        engine.registerStream("MIXED", SCHEMA_READING);

        int next = 0;
        for (int round = 0; round < 20; round++) {
            List<Event> batch = new ArrayList<>();
            for (int i = 0; i < 100; i++)
                batch.add(new SimpleEvent(new Object[]{next++}, 1L));
            engine.pushBatch("MIXED", batch);
            push("MIXED", new Object[]{next++}, 1L);
        }
        engine.awaitApplied();

        List<Event> events = stored("MIXED");
        Assert.assertEquals(next, events.size());
        assertStrictlyIncreasing("batches and single events share one sequence", systemTimesOf(events));
        for (int i = 0; i < next; i++)
            Assert.assertEquals("the global order must be the order of the calls",
                    i, ((Number) events.get(i).get(0)).intValue());
    }

    // -------------------------------------------------------------------------
    // failures on the asynchronous path
    // -------------------------------------------------------------------------

    @Test
    public void anEventForAnUnknownStreamDoesNotStopTheWriter() throws Exception {
        engine.registerStream("GOOD", SCHEMA_READING);

        push("NEVER_REGISTERED", new Object[]{1}, 1L);
        try {
            engine.awaitApplied();
            Assert.fail("an unknown stream must not pass silently");
        } catch (IOException | RuntimeException expected) {
            // the barrier shares the failed batch; the writer itself must survive
        }

        push("GOOD", new Object[]{7}, 2L);
        engine.awaitApplied();

        List<Event> events = stored("GOOD");
        Assert.assertEquals("later events must still be applied", 1, events.size());
        Assert.assertEquals(7, ((Number) events.get(0).get(0)).intValue());
    }

    @Test
    public void aFailedBatchLeavesAPrefixAndLaterBatchesStillWork() throws Exception {
        engine.registerStream("PREFIX", SCHEMA_READING);

        List<Event> batch = new ArrayList<>();
        batch.add(new SimpleEvent(new Object[]{1}, 1L));
        batch.add(new SimpleEvent(new Object[]{2}, 2L));
        engine.pushBatch("PREFIX", batch);
        engine.awaitApplied();
        Assert.assertEquals(2, stored("PREFIX").size());

        push("UNKNOWN_STREAM", new Object[]{3}, 3L);
        try {
            engine.awaitApplied();
            Assert.fail("an unknown stream must not pass silently");
        } catch (IOException | RuntimeException expected) {
            // expected: the entry could not be applied
        }

        push("PREFIX", new Object[]{4}, 4L);
        engine.awaitApplied();

        List<Event> events = stored("PREFIX");
        Assert.assertEquals("a failing entry must not cost the stream its later events", 3, events.size());
        assertStrictlyIncreasing("the surviving events stay ordered", systemTimesOf(events));
    }

    @Test
    public void aDelegateThatThrowsOnEveryResultNeverBlocksStorage() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        engine.subscribe("Q_ANGRY", "SELECT * FROM MATCH(reading:INTEGER)", UNUSED_URL + "angry");

        AtomicInteger offered = new AtomicInteger();
        engine.setResultDelegate("Q_ANGRY", event -> {
            offered.incrementAndGet();
            throw new RuntimeException("boom");
        });

        for (int i = 0; i < 200; i++)
            push("SENSOR", new Object[]{i}, 1L);
        engine.awaitApplied();

        Assert.assertEquals("every result must be offered", 200, offered.get());
        Assert.assertEquals("every result must be stored", 200, stored("Q_ANGRY").size());
        assertStrictlyIncreasing("storage order must not suffer", systemTimesOf(stored("Q_ANGRY")));
    }

    @Test
    public void aDelegateThatCallsBackIntoTheEngineDoesNotDeadlock() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        engine.registerStream("ECHO", SCHEMA_READING);
        engine.subscribe("Q_ECHO", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 100",
                UNUSED_URL + "echo");

        AtomicInteger echoed = new AtomicInteger();
        engine.setResultDelegate("Q_ECHO", event -> {
            engine.pushEvent("ECHO", new SimpleEvent(new Object[]{echoed.incrementAndGet()}, 1L));
        });

        for (int i = 0; i < 20; i++)
            push("SENSOR", new Object[]{200 + i}, 1L);
        engine.awaitApplied();
        engine.awaitApplied();

        Assert.assertEquals("the delegate must have run for every result", 20, echoed.get());
        Assert.assertEquals("events pushed from a delegate must be stored too", 20, stored("ECHO").size());
    }

    // -------------------------------------------------------------------------
    // restarts
    // -------------------------------------------------------------------------

    @Test
    public void stoppingAndStartingTheWriterKeepsOneOrder() throws Exception {
        engine.registerStream("CYCLED", SCHEMA_READING);

        int next = 0;
        for (int cycle = 0; cycle < 5; cycle++) {
            for (int i = 0; i < 100; i++)
                push("CYCLED", new Object[]{next++}, 1L);
            engine.stopWriter();
            engine.startWriter();
        }
        engine.awaitApplied();

        List<Event> events = stored("CYCLED");
        Assert.assertEquals("a restart must not lose anything", next, events.size());
        assertStrictlyIncreasing("a restart must not disturb the order", systemTimesOf(events));
        for (int i = 0; i < next; i++)
            Assert.assertEquals(i, ((Number) events.get(i).get(0)).intValue());
    }

    @Test
    public void stoppingTheWriterTwiceIsHarmless() throws Exception {
        engine.registerStream("TWICE", SCHEMA_READING);
        push("TWICE", new Object[]{1}, 1L);

        engine.stopWriter();
        engine.stopWriter();
        Assert.assertEquals(1, stored("TWICE").size());

        engine.startWriter();
        engine.startWriter();
        push("TWICE", new Object[]{2}, 2L);
        engine.awaitApplied();
        Assert.assertEquals(2, stored("TWICE").size());
    }

    @Test
    public void reopeningTheEngineContinuesTheSystemTimeSequence() throws Exception {
        engine.registerStream("PERSISTED", SCHEMA_READING);
        for (int i = 0; i < 50; i++)
            push("PERSISTED", new Object[]{i}, 1L);
        engine.awaitApplied();

        long lastBefore = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Long> before = systemTimesOf(stored("PERSISTED"));
        closeEngine();

        open();
        engine.registerStream("AFTER_RESTART", SCHEMA_READING);
        push("AFTER_RESTART", new Object[]{1}, 1L);
        engine.awaitApplied();

        List<Long> after = systemTimesOf(stored("AFTER_RESTART"));
        Assert.assertFalse(after.isEmpty());
        Assert.assertTrue("a restarted engine must not reuse system times: "
                        + after.get(0) + " <= " + lastBefore,
                after.get(0) > lastBefore);
        Assert.assertTrue("the sequence must not rewind below what was stored",
                after.get(0) > before.get(before.size() - 1));
    }

    @Test
    public void eventsStoredBeforeACloseAreStillThereAfterReopening() throws Exception {
        engine.registerStream("DURABLE", SCHEMA_READING);
        for (int i = 0; i < 100; i++)
            push("DURABLE", new Object[]{i}, 1L);
        closeEngine();

        open();
        List<Event> events = stored("DURABLE");
        Assert.assertEquals("a clean close must flush and keep everything", 100, events.size());
        for (int i = 0; i < 100; i++)
            Assert.assertEquals(i, ((Number) events.get(i).get(0)).intValue());
    }

    /** After a clean restart, does a subscription still store its results? */
    @Test
    public void subscriptionKeepsPersistingResultsAfterARestart() throws Exception {
        engine.registerStream("RESTART_SRC", SCHEMA_READING);
        subscribeCollecting("Q_RESTART", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        push("RESTART_SRC", new Object[]{1}, 1L);
        engine.awaitApplied();
        Assert.assertEquals("the result must be stored before the restart", 1, stored("Q_RESTART").size());

        closeEngine();
        open();

        Assert.assertTrue("the query must come back", jepcEngine.queryExists("Q_RESTART"));
        Assert.assertTrue("the result stream must survive", chronicleEngine.streamExists("Q_RESTART"));

        push("RESTART_SRC", new Object[]{2}, 2L);
        engine.awaitApplied();
        Assert.assertEquals("a restarted subscription must keep storing its results",
                2, stored("Q_RESTART").size());
    }

    /** And can an old result still be audited after the restart? */
    @Test
    public void verifyStillWorksForAResultStoredBeforeARestart() throws Exception {
        engine.registerStream("AUDIT_SRC", SCHEMA_READING);
        subscribeCollecting("Q_AUDIT", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 10");

        push("AUDIT_SRC", new Object[]{42}, 1L);
        engine.awaitApplied();
        long resultTime = stored("Q_AUDIT").get(0).getStartingSystemTime();

        closeEngine();
        open();

        VerifyResponse response = engine.verify("Q_AUDIT", resultTime);
        int returned = 0;
        for (VerifyResponse.StreamEntry entry : response.getEntries()) {
            for (Event contributing : entry.getEvents()) {
                Assert.assertEquals(42, ((Number) contributing.get(0)).intValue());
                returned++;
            }
        }
        Assert.assertEquals("the audit trail must survive a restart", 1, returned);
    }

    /** The bookkeeping streams themselves must come back intact. */
    @Test
    public void metadataStreamsSurviveARestart() throws Exception {
        engine.registerStream("META_SURVIVOR", SCHEMA_READING);
        subscribeCollecting("Q_SURVIVOR", "SELECT * FROM MATCH(reading:INTEGER)");

        int allStreamsBefore = stored("ALLSTREAMS").size();
        int consumersBefore = stored("CONSUMERQUERIES").size();
        int contributeBefore = stored("CONTRIBUTE_Q_SURVIVOR").size();

        closeEngine();
        open();

        Assert.assertEquals("ALLSTREAMS must survive", allStreamsBefore, stored("ALLSTREAMS").size());
        Assert.assertEquals("CONSUMERQUERIES must survive", consumersBefore, stored("CONSUMERQUERIES").size());
        Assert.assertEquals("the contribute stream must survive",
                contributeBefore, stored("CONTRIBUTE_Q_SURVIVOR").size());
    }

    @Test(expected = IllegalStateException.class)
    public void pushingAfterCloseIsRejected() throws Exception {
        engine.registerStream("CLOSED", SCHEMA_READING);
        closeEngine();
        push("CLOSED", new Object[]{1}, 1L);
    }

    // -------------------------------------------------------------------------
    // races against the writer
    // -------------------------------------------------------------------------

    @Test
    public void registeringStreamsWhileEventsAreFlowingDoesNotDeadlock() throws Exception {
        engine.registerStream("FLOW", SCHEMA_READING);

        AtomicBoolean stop = new AtomicBoolean();
        AtomicInteger pushed = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread producer = new Thread(() -> {
            try {
                while (!stop.get() && pushed.get() < 200_000) {
                    push("FLOW", new Object[]{pushed.getAndIncrement()}, 1L);
                }
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        producer.start();

        for (int i = 0; i < 25; i++)
            engine.registerStream("CONCURRENT_" + i, SCHEMA_READING);

        stop.set(true);
        producer.join(30_000);
        Assert.assertFalse("the producer must finish", producer.isAlive());
        Assert.assertNull("the producer must not fail", failure.get());

        engine.awaitApplied();
        Assert.assertEquals("every pushed event must be stored", pushed.get(), stored("FLOW").size());
        for (int i = 0; i < 25; i++)
            Assert.assertTrue(chronicleEngine.streamExists("CONCURRENT_" + i));
    }

    @Test
    public void subscribingWhileEventsAreFlowingOnlySeesLaterEvents() throws Exception {
        engine.registerStream("LIVE", SCHEMA_READING);

        for (int i = 0; i < 500; i++)
            push("LIVE", new Object[]{i}, 1L);

        subscribeCollecting("Q_LATE_SUB", "SELECT * FROM MATCH(reading:INTEGER)");

        for (int i = 0; i < 100; i++)
            push("LIVE", new Object[]{1000 + i}, 1L);
        engine.awaitApplied();

        List<Event> results = stored("Q_LATE_SUB");
        Assert.assertTrue("a subscription cannot see what was processed before it existed: " + results.size(),
                results.size() <= 600);
        Assert.assertTrue("it must see the events pushed after it", results.size() >= 100);
        for (Event result : results)
            Assert.assertTrue("no result may come from before the subscription",
                    ((Number) result.get(0)).intValue() >= 0);
    }

    @Test
    public void manyProducersAndManySubscriptionsStayConsistent() throws Exception {
        engine.registerStream("BUSY", SCHEMA_READING);
        subscribeCollecting("Q_ALL_BUSY", "SELECT * FROM MATCH(reading:INTEGER)");
        subscribeCollecting("Q_EVEN_BUSY", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 2999");
        subscribeCollecting("Q_SMALL_BUSY", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading < 100");

        int threads = 6;
        int perThread = 300;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int t = 0; t < threads; t++) {
            final int base = t * perThread;
            new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < perThread; i++)
                        push("BUSY", new Object[]{base + i}, 1L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        start.countDown();
        Assert.assertTrue(done.await(120, TimeUnit.SECONDS));
        engine.awaitApplied();

        int total = threads * perThread;
        Assert.assertEquals(total, stored("BUSY").size());
        Assert.assertEquals("every event must reach every matching subscription",
                total, stored("Q_ALL_BUSY").size());
        Assert.assertEquals("100 of the values are below 100", 100, stored("Q_SMALL_BUSY").size());

        Set<Long> allSystemTimes = new HashSet<>();
        int seen = 0;
        for (String stream : new String[]{"BUSY", "Q_ALL_BUSY", "Q_EVEN_BUSY", "Q_SMALL_BUSY"}) {
            List<Long> times = systemTimesOf(stored(stream));
            assertStrictlyIncreasing(stream + " must stay ordered", times);
            allSystemTimes.addAll(times);
            seen += times.size();
        }
        Assert.assertEquals("system times must stay unique under contention", seen, allSystemTimes.size());
    }

    @Test
    public void awaitAppliedFromManyThreadsAtOnceAlwaysReturns() throws Exception {
        engine.registerStream("BARRIER", SCHEMA_READING);
        for (int i = 0; i < 500; i++)
            push("BARRIER", new Object[]{i}, 1L);

        int waiters = 8;
        CountDownLatch done = new CountDownLatch(waiters);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        for (int i = 0; i < waiters; i++) {
            new Thread(() -> {
                try {
                    engine.awaitApplied();
                } catch (Throwable t) {
                    failure.set(t);
                } finally {
                    done.countDown();
                }
            }).start();
        }
        Assert.assertTrue("every waiter must be released", done.await(60, TimeUnit.SECONDS));
        Assert.assertNull("no waiter may fail", failure.get());
        Assert.assertEquals(500, stored("BARRIER").size());
    }

    @Test
    public void awaitAppliedOnIdleQueuesReturnsImmediately() throws Exception {
        engine.awaitApplied();
        engine.awaitApplied();
        engine.registerStream("IDLE", SCHEMA_READING);
        engine.awaitApplied();
        Assert.assertEquals(0, stored("IDLE").size());
    }

    @Test
    public void swappingTheDelegateMidStreamLosesNoResult() throws Exception {
        engine.registerStream("SWAP", SCHEMA_READING);
        Collector first = subscribeCollecting("Q_SWAP", "SELECT * FROM MATCH(reading:INTEGER)");

        for (int i = 0; i < 50; i++)
            push("SWAP", new Object[]{i}, 1L);
        engine.awaitApplied();

        Collector second = new Collector();
        engine.setResultDelegate("Q_SWAP", second);

        for (int i = 50; i < 100; i++)
            push("SWAP", new Object[]{i}, 1L);
        engine.awaitApplied();

        Assert.assertEquals("every result must be stored", 100, stored("Q_SWAP").size());
        Assert.assertEquals("every result must reach one of the delegates",
                100, first.size() + second.size());
        Assert.assertEquals(50, first.size());
        Assert.assertEquals(50, second.size());
    }

    // -------------------------------------------------------------------------
    // no feedback, odd input, stream lifecycle
    // -------------------------------------------------------------------------

    @Test
    public void resultsAreNeverPushedBackIntoTheProcessingEngine() throws Exception {
        engine.registerStream("SOURCE", SCHEMA_READING);
        Collector produced = subscribeCollecting("Q_PRODUCER", "SELECT * FROM MATCH(reading:INTEGER)");
        Collector watching = subscribeCollecting("Q_WATCHER", "SELECT * FROM MATCH(reading:INTEGER)");

        for (int i = 0; i < 25; i++)
            push("SOURCE", new Object[]{i}, 1L);
        engine.awaitApplied();
        engine.awaitApplied();

        Assert.assertEquals("one result per input, never more", 25, stored("Q_PRODUCER").size());
        Assert.assertEquals("a result must not be processed as if it were an input",
                25, stored("Q_WATCHER").size());
        Assert.assertEquals(25, produced.size());
        Assert.assertEquals(25, watching.size());
    }

    @Test
    public void applicationTimeGoingBackwardsDoesNotDisturbSystemTime() throws Exception {
        engine.registerStream("BACKWARDS", SCHEMA_READING);

        for (int i = 100; i > 0; i--)
            push("BACKWARDS", new Object[]{i}, i);
        engine.awaitApplied();

        List<Event> events = stored("BACKWARDS");
        Assert.assertEquals(100, events.size());
        assertStrictlyIncreasing("system time follows arrival, not application time",
                systemTimesOf(events));
        Assert.assertEquals("the first stored event is the one pushed first",
                100, ((Number) events.get(0).get(0)).intValue());
    }

    @Test
    public void largeStringPayloadsSurviveTheQueue() throws Exception {
        engine.registerStream("TEXTS", SCHEMA_TEXT);

        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < 100; i++)
            builder.append("abcdefghij");
        String large = builder.toString();

        for (int i = 0; i < 20; i++)
            push("TEXTS", new Object[]{large + i}, 1L);
        engine.awaitApplied();

        List<Event> events = stored("TEXTS");
        Assert.assertEquals(20, events.size());
        for (int i = 0; i < 20; i++)
            Assert.assertEquals("a large payload must survive unchanged",
                    large + i, events.get(i).get(0, String.class));
    }

    @Test
    public void anEmptyBatchChangesNothing() throws Exception {
        engine.registerStream("EMPTY", SCHEMA_READING);

        engine.pushBatch("EMPTY", new ArrayList<>());
        engine.singleThreadedBatchInsert(new ArrayList<>(), new ArrayList<>());
        engine.awaitApplied();
        Assert.assertEquals(0, stored("EMPTY").size());

        push("EMPTY", new Object[]{1}, 1L);
        engine.awaitApplied();
        Assert.assertEquals("the queue must still work after an empty batch", 1, stored("EMPTY").size());
    }

    @Test
    public void aStreamCanBeRemovedAndRegisteredAgainUnderTheSameName() throws Exception {
        engine.registerStream("RECYCLED", SCHEMA_READING);
        for (int i = 0; i < 20; i++)
            push("RECYCLED", new Object[]{i}, 1L);
        engine.removeStream("RECYCLED");
        Assert.assertFalse(chronicleEngine.streamExists("RECYCLED"));

        engine.registerStream("RECYCLED", SCHEMA_TEXT);
        push("RECYCLED", new Object[]{"fresh"}, 1L);
        engine.awaitApplied();

        List<Event> events = stored("RECYCLED");
        Assert.assertEquals("the new stream must start empty", 1, events.size());
        Assert.assertEquals("fresh", events.get(0).get(0, String.class));
    }

    @Test
    public void removingOneOfTwoSourcesLeavesTheOtherSubscriptionIntact() throws Exception {
        engine.registerStream("SRC_A", SCHEMA_READING);
        engine.registerStream("SRC_B", SCHEMA_READING);
        subscribeCollecting("Q_TWO_SRC", "SELECT * FROM MATCH(reading:INTEGER)");

        push("SRC_A", new Object[]{1}, 1L);
        push("SRC_B", new Object[]{2}, 2L);
        engine.awaitApplied();
        Assert.assertEquals(2, stored("Q_TWO_SRC").size());

        engine.removeStream("SRC_A");

        push("SRC_B", new Object[]{3}, 3L);
        engine.awaitApplied();
        Assert.assertEquals("the surviving source must keep feeding the subscription",
                3, stored("Q_TWO_SRC").size());

        Event last = stored("Q_TWO_SRC").get(2);
        VerifyResponse response = engine.verify("Q_TWO_SRC", last.getStartingSystemTime());
        for (VerifyResponse.StreamEntry entry : response.getEntries())
            Assert.assertNotEquals("a removed stream cannot be returned by verify",
                    "SRC_A", entry.getStreamName());
    }

    @Test
    public void manyStreamsUnderOneClusteredIndexAllReceiveTheirEvents() throws Exception {
        List<String> streams = new ArrayList<>();
        for (int i = 0; i < 20; i++)
            streams.add("CLUSTERED_" + i);
        engine.registerClusteredIndex("BIG_INDEX", streams, SCHEMA_READING);
        subscribeCollecting("Q_CLUSTERED", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        for (int round = 1; round <= 10; round++)
            for (String stream : streams)
                push(stream, new Object[]{round}, round);
        engine.awaitApplied();

        Set<Long> allTimes = new HashSet<>();
        int total = 0;
        for (String stream : streams) {
            List<Long> times = systemTimesOf(stored(stream));
            Assert.assertEquals(stream + " must hold all its events", 10, times.size());
            assertStrictlyIncreasing(stream + " must stay ordered", times);
            allTimes.addAll(times);
            total += times.size();
        }
        Assert.assertEquals("clustered streams must not share system times", total, allTimes.size());
        Assert.assertEquals("every event of every clustered stream must reach the subscription",
                200, stored("Q_CLUSTERED").size());
    }

    @Test
    public void metadataOvertakesABacklogOfQueuedEvents() throws Exception {
        engine.registerStream("BACKLOG", SCHEMA_READING);

        int backlog = 300_000;
        for (int i = 0; i < backlog; i++)
            push("BACKLOG", new Object[]{i}, 1L);

        long start = System.nanoTime();
        engine.registerStream("JUMPED_THE_QUEUE", SCHEMA_READING);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        List<Event> registrations = stored("ALLSTREAMS");
        long registrationTime = registrations.get(registrations.size() - 1).getStartingSystemTime();

        engine.awaitApplied();
        List<Long> backlogTimes = systemTimesOf(stored("BACKLOG"));
        long lastBacklogTime = backlogTimes.get(backlogTimes.size() - 1);

        Assert.assertTrue("a registration must not wait for the whole backlog: " + elapsedMs + " ms",
                elapsedMs < 10_000);
        Assert.assertTrue("the metadata record must overtake events queued before it: "
                        + registrationTime + " vs " + lastBacklogTime,
                registrationTime < lastBacklogTime);
        Assert.assertEquals("overtaking must not cost the backlog anything", backlog, backlogTimes.size());
        assertStrictlyIncreasing("the backlog keeps its own order", backlogTimes);
    }

    @Test
    public void metadataRecordsKeepTheirOwnOrder() throws Exception {
        engine.registerStream("META_A", SCHEMA_READING);
        engine.registerStream("META_B", SCHEMA_READING);
        subscribeCollecting("Q_META", "SELECT * FROM MATCH(reading:INTEGER)");
        engine.unsubscribe("Q_META");

        assertStrictlyIncreasing("stream registrations keep their order",
                systemTimesOf(stored("ALLSTREAMS")));
        List<Event> consumers = stored("CONSUMERQUERIES");
        Assert.assertEquals(2, consumers.size());
        assertStrictlyIncreasing("consumer records keep their order", systemTimesOf(consumers));
        Assert.assertEquals("CREATE", consumers.get(0).get(2, String.class));
        Assert.assertEquals("REMOVE", consumers.get(1).get(2, String.class));
    }

    @Test
    public void metadataFromManyThreadsAtOnceAllLands() throws Exception {
        int threads = 6;
        CountDownLatch go = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        long before = chronicleEngine.getStreamInfo("ALLSTREAMS").getEventCount();

        for (int t = 0; t < threads; t++) {
            final int id = t;
            new Thread(() -> {
                try {
                    go.await();
                    for (int i = 0; i < 10; i++)
                        engine.registerStream("PARALLEL_" + id + "_" + i, SCHEMA_READING);
                } catch (Throwable e) {
                    failure.set(e);
                } finally {
                    done.countDown();
                }
            }).start();
        }
        go.countDown();
        Assert.assertTrue("every registration must finish", done.await(120, TimeUnit.SECONDS));
        Assert.assertNull("no registration may fail", failure.get());

        Assert.assertEquals("every registration must be recorded exactly once",
                before + threads * 10, chronicleEngine.getStreamInfo("ALLSTREAMS").getEventCount());
        assertStrictlyIncreasing("concurrent registrations still get one order",
                systemTimesOf(stored("ALLSTREAMS")));
        for (int t = 0; t < threads; t++)
            for (int i = 0; i < 10; i++)
                Assert.assertTrue(chronicleEngine.streamExists("PARALLEL_" + t + "_" + i));
    }

    /**
     * A stream registered while a subscription is already live must have its contribute record
     * stamped before any of its events, otherwise verify silently drops the stream.
     */
    @Test
    public void contributeRecordPrecedesEveryEventOfTheStreamItNames() throws Exception {
        engine.registerStream("FIRST_SRC", SCHEMA_READING);
        subscribeCollecting("Q_LATECOMER", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        engine.registerStream("LATE_SRC", SCHEMA_READING);
        for (int i = 1; i <= 200; i++)
            push("LATE_SRC", new Object[]{i}, i);
        engine.awaitApplied();

        long contributeTime = -1L;
        for (Event record : stored("CONTRIBUTE_Q_LATECOMER"))
            if ("LATE_SRC".equals(record.get(0, String.class)))
                contributeTime = record.getStartingSystemTime();
        Assert.assertTrue("the late stream must have a contribute record", contributeTime >= 0);

        List<Long> eventTimes = systemTimesOf(stored("LATE_SRC"));
        Assert.assertEquals(200, eventTimes.size());
        Assert.assertTrue("the contribute record must precede the first event of the stream: "
                        + contributeTime + " vs " + eventTimes.get(0),
                contributeTime < eventTimes.get(0));
    }

    /**
     * A producer pushes the moment the stream exists, so events are queued while registerStream is
     * still running. With the registration and its contribute records in one metadata batch the
     * ordering holds by construction.
     *
     * <p>Note: this test also passed with the contribute records submitted as a separate entry —
     * the window between the stream going live and the writer polling the incoming queue is only
     * microseconds wide, so it could not be hit from here. It guards the invariant, it does not
     * reproduce a failure.
     */
    @Test
    public void contributeRecordWinsAgainstAProducerRacingTheRegistration() throws Exception {
        engine.registerStream("RACE_FIRST", SCHEMA_READING);
        subscribeCollecting("Q_RACE_REG", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        AtomicInteger pushed = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread producer = new Thread(() -> {
            try {
                while (!chronicleEngine.streamExists("RACE_SRC"))
                    Thread.onSpinWait();
                for (int i = 1; i <= 50_000; i++) {
                    push("RACE_SRC", new Object[]{i}, i);
                    pushed.incrementAndGet();
                }
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        producer.start();

        engine.registerStream("RACE_SRC", SCHEMA_READING);

        producer.join(60_000);
        Assert.assertFalse("the producer must finish", producer.isAlive());
        Assert.assertNull("the producer must not fail", failure.get());
        engine.awaitApplied();

        long contributeTime = -1L;
        for (Event record : stored("CONTRIBUTE_Q_RACE_REG"))
            if ("RACE_SRC".equals(record.get(0, String.class)))
                contributeTime = record.getStartingSystemTime();
        Assert.assertTrue("the raced stream must have a contribute record", contributeTime >= 0);

        List<Long> eventTimes = systemTimesOf(stored("RACE_SRC"));
        Assert.assertEquals(pushed.get(), eventTimes.size());
        Assert.assertTrue("no event may be stamped before the contribute record: "
                        + contributeTime + " vs first event " + eventTimes.get(0),
                contributeTime < eventTimes.get(0));
    }

    /** The end of the same story: verify must resolve the stream for its very first result. */
    @Test
    public void verifyResolvesAStreamRegisteredAfterTheSubscription() throws Exception {
        engine.registerStream("FIRST_SRC", SCHEMA_READING);
        subscribeCollecting("Q_RESOLVE", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        engine.registerStream("ADDED_SRC", SCHEMA_READING);
        push("ADDED_SRC", new Object[]{42}, 1L);
        engine.awaitApplied();

        List<Event> results = stored("Q_RESOLVE");
        Assert.assertEquals("the newly registered stream must produce a result", 1, results.size());

        VerifyResponse response = engine.verify("Q_RESOLVE", results.get(0).getStartingSystemTime());
        boolean found = false;
        for (VerifyResponse.StreamEntry entry : response.getEntries())
            found |= entry.getStreamName().equals("ADDED_SRC");
        Assert.assertTrue("verify must name the stream that caused the very first result", found);
    }

    /** Same guarantee for the streams of a clustered index. */
    @Test
    public void contributeRecordsOfAClusteredIndexPrecedeTheirEvents() throws Exception {
        engine.registerStream("CI_FIRST", SCHEMA_READING);
        subscribeCollecting("Q_CLUSTER_LATE", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        List<String> streams = java.util.Arrays.asList("CI_A", "CI_B", "CI_C");
        engine.registerClusteredIndex("CI_LATE_INDEX", streams, SCHEMA_READING);
        for (String stream : streams)
            for (int i = 1; i <= 50; i++)
                push(stream, new Object[]{i}, i);
        engine.awaitApplied();

        for (String stream : streams) {
            long contributeTime = -1L;
            for (Event record : stored("CONTRIBUTE_Q_CLUSTER_LATE"))
                if (stream.equals(record.get(0, String.class)))
                    contributeTime = record.getStartingSystemTime();
            Assert.assertTrue(stream + " must have a contribute record", contributeTime >= 0);
            Assert.assertTrue(stream + ": contribute must precede its first event",
                    contributeTime < systemTimesOf(stored(stream)).get(0));
        }
    }

    @Test
    public void unsubscribingWhileResultsAreStillQueuedIsSafe() throws Exception {
        engine.registerStream("RACE", SCHEMA_READING);
        subscribeCollecting("Q_RACE", "SELECT * FROM MATCH(reading:INTEGER)");

        for (int i = 0; i < 1000; i++)
            push("RACE", new Object[]{i}, 1L);
        engine.unsubscribe("Q_RACE");
        engine.awaitApplied();

        List<Event> results = stored("Q_RACE");
        Assert.assertTrue("no result may be invented after unsubscribe: " + results.size(),
                results.size() <= 1000);
        assertStrictlyIncreasing("whatever was stored must be ordered", systemTimesOf(results));

        push("RACE", new Object[]{9999}, 1L);
        engine.awaitApplied();
        Assert.assertEquals("the engine must keep working after the race",
                1001, stored("RACE").size());
    }
}

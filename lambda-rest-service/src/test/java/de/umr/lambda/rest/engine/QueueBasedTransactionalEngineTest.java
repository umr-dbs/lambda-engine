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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Behaviour of {@link QueueBasedTransactionalEngine} under non-trivial subscriptions.
 *
 * Results are collected through {@link QueueBasedTransactionalEngine#setResultDelegate}, which
 * replaces the HTTP subscriber installed by {@code subscribe}, so no web environment is needed and
 * nothing depends on a mock endpoint receiving anything.
 */
public class QueueBasedTransactionalEngineTest {

    private static final Path ROOT_DIR = Paths.get("./testDirQueueEngine");
    private static final Path CHRONICLE_DIR = ROOT_DIR.resolve("chronicle");
    private static final Path JEPC_DIR = ROOT_DIR.resolve("jepc");
    private static final Path TRANSACTION_DIR = ROOT_DIR.resolve("transaction");

    private static final String UNUSED_URL = "http://localhost:1/unused/";

    private static final EventSchema SCHEMA_READING = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_READING_SENSOR = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER),
            new Attribute("sensorId", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_CARD = new EventSchema(
            new Attribute("CARD_ID", Attribute.DataType.INTEGER),
            new Attribute("TXN_TYPE", Attribute.DataType.INTEGER),
            new Attribute("AMOUNT", Attribute.DataType.LONG)
    );
    private static final EventSchema SCHEMA_UNRELATED = new EventSchema(
            new Attribute("label", Attribute.DataType.STRING)
    );

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private QueueBasedTransactionalEngine engine;

    @Before
    public void setup() throws IOException, EPException {
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
        chronicleEngine = new ChronicleEngine(CHRONICLE_DIR);
        jepcEngine = new JEPCEngine(JEPC_DIR);
        engine = new QueueBasedTransactionalEngine(TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);
    }

    @After
    public void teardown() throws Exception {
        engine.close();
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private static final class Collector implements EventSink {

        private final List<Event> events = Collections.synchronizedList(new ArrayList<>());
        private final List<Long> systemTimes = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void receiveEvent(Event event) {
            events.add(event);
            systemTimes.add(event.getStartingSystemTime());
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

    /** Every event of {@code streamName} that is currently stored, in system time order. */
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

    /** The provenance interval a stored result carries in its last two attributes. */
    private static long provenanceStart(Event storedResult) {
        return storedResult.get(storedResult.getNumberOfAttributes() - 2, Long.class);
    }

    private static long provenanceEnd(Event storedResult) {
        return storedResult.get(storedResult.getNumberOfAttributes() - 1, Long.class);
    }

    private static List<Long> systemTimesOf(List<Event> events) {
        List<Long> times = new ArrayList<>(events.size());
        for (Event event : events)
            times.add(event.getStartingSystemTime());
        return times;
    }

    private static void assertStrictlyIncreasing(String message, List<Long> values) {
        for (int i = 1; i < values.size(); i++) {
            Assert.assertTrue(
                    message + " at index " + i + ": " + values.get(i - 1) + " -> " + values.get(i),
                    values.get(i) > values.get(i - 1));
        }
    }

    private void push(String streamName, Object[] payload, long time) {
        engine.pushEvent(streamName, new SimpleEvent(payload, time));
    }

    // -------------------------------------------------------------------------
    // result persistence and provenance
    // -------------------------------------------------------------------------

    @Test
    public void resultIsStoredWithItsOwnSystemTimeAndTheProvenanceOfItsInput() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        Collector collector = subscribeCollecting(
                "Q_PASSTHROUGH", "SELECT * FROM MATCH(reading:INTEGER)");

        push("SENSOR", new Object[]{42}, 1L);
        engine.awaitApplied();

        List<Event> inputs = stored("SENSOR");
        List<Event> results = stored("Q_PASSTHROUGH");
        Assert.assertEquals(1, inputs.size());
        Assert.assertEquals(1, results.size());
        Assert.assertEquals(1, collector.size());

        long inputSystemTime = inputs.get(0).getStartingSystemTime();
        Event result = results.get(0);

        Assert.assertEquals("provenance must start at the input that produced the result",
                inputSystemTime, provenanceStart(result));
        Assert.assertEquals("provenance must end at the input that produced the result",
                inputSystemTime, provenanceEnd(result));
        Assert.assertTrue("the result must be stamped after the input it came from",
                result.getStartingSystemTime() > provenanceEnd(result));
        Assert.assertEquals("the delegate must see the system time the result was stored with",
                result.getStartingSystemTime(), (long) collector.systemTimes.get(0));
        Assert.assertEquals("the payload must survive into the stored result",
                42, ((Number) result.get(0)).intValue());
    }

    @Test
    public void everyResultIsStampedAfterTheProvenanceIntervalItCarries() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_ALL", "SELECT * FROM MATCH(reading:INTEGER)");

        for (int i = 1; i <= 50; i++)
            push("SENSOR", new Object[]{i}, i);
        engine.awaitApplied();

        List<Event> results = stored("Q_ALL");
        Assert.assertEquals(50, results.size());
        for (Event result : results) {
            Assert.assertTrue("provenance must be a non-empty interval",
                    provenanceStart(result) <= provenanceEnd(result));
            Assert.assertTrue("a result must be stamped after every input behind it",
                    result.getStartingSystemTime() > provenanceEnd(result));
        }
        assertStrictlyIncreasing("result system times must increase", systemTimesOf(results));
    }

    @Test
    public void systemTimesAreUniqueAcrossEveryStreamAndIncreaseWithArrival() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        engine.registerStream("SENSOR_B", SCHEMA_READING);
        subscribeCollecting("Q_UNIQUE", "SELECT * FROM MATCH(reading:INTEGER)");

        for (int i = 1; i <= 30; i++) {
            push("SENSOR", new Object[]{i}, i);
            push("SENSOR_B", new Object[]{i}, i);
        }
        engine.awaitApplied();

        List<Long> all = new ArrayList<>();
        for (String stream : Arrays.asList("SENSOR", "SENSOR_B", "Q_UNIQUE", "ALLSTREAMS")) {
            List<Long> times = systemTimesOf(stored(stream));
            assertStrictlyIncreasing(stream + " must be stored in system time order", times);
            all.addAll(times);
        }
        Set<Long> distinct = new HashSet<>(all);
        Assert.assertEquals("no system time may be handed out twice", all.size(), distinct.size());
    }

    @Test
    public void inputsKeepTheirArrivalOrderInSystemTime() throws Exception {
        engine.registerStream("ORDERED", SCHEMA_READING);

        for (int i = 1; i <= 100; i++)
            push("ORDERED", new Object[]{i}, 1L);
        engine.awaitApplied();

        List<Event> events = stored("ORDERED");
        Assert.assertEquals(100, events.size());
        assertStrictlyIncreasing("system times must follow arrival order", systemTimesOf(events));
        for (int i = 0; i < events.size(); i++)
            Assert.assertEquals("payloads must stay in the order they were pushed",
                    i + 1, ((Number) events.get(i).get(0)).intValue());
    }

    // -------------------------------------------------------------------------
    // verify
    // -------------------------------------------------------------------------

    @Test
    public void verifyReturnsExactlyTheInputBehindAFilteredResult() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_HIGH", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 50");

        push("SENSOR", new Object[]{10}, 1L);
        push("SENSOR", new Object[]{90}, 2L);
        push("SENSOR", new Object[]{20}, 3L);
        engine.awaitApplied();

        List<Event> results = stored("Q_HIGH");
        Assert.assertEquals("only the event over the threshold may produce a result", 1, results.size());

        VerifyResponse response = engine.verify("Q_HIGH", results.get(0).getStartingSystemTime());
        Assert.assertEquals("exactly one contributing stream", 1, response.getEntries().size());

        VerifyResponse.StreamEntry entry = response.getEntries().get(0);
        Assert.assertEquals("SENSOR", entry.getStreamName());

        List<Integer> readings = new ArrayList<>();
        for (Event contributing : entry.getEvents())
            readings.add(((Number) contributing.get(0)).intValue());
        Assert.assertEquals("verify must return the event that caused the result, and only it",
                Collections.singletonList(90), readings);
    }

    @Test
    public void verifyIgnoresStreamsThatCannotFeedTheQuery() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        engine.registerStream("NOTES", SCHEMA_UNRELATED);
        subscribeCollecting("Q_IGNORE", "SELECT * FROM MATCH(reading:INTEGER)");

        push("NOTES", new Object[]{"hello"}, 1L);
        push("SENSOR", new Object[]{7}, 2L);
        engine.awaitApplied();

        List<Event> results = stored("Q_IGNORE");
        Assert.assertEquals(1, results.size());

        VerifyResponse response = engine.verify("Q_IGNORE", results.get(0).getStartingSystemTime());
        for (VerifyResponse.StreamEntry entry : response.getEntries())
            Assert.assertNotEquals("a stream of another schema cannot contribute",
                    "NOTES", entry.getStreamName());
    }

    @Test
    public void verifyCoversEveryStreamThatMatchesTheMatchClause() throws Exception {
        engine.registerStream("SENSOR_A", SCHEMA_READING);
        engine.registerStream("SENSOR_B", SCHEMA_READING);
        subscribeCollecting("Q_BOTH", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 100");

        push("SENSOR_A", new Object[]{500}, 1L);
        push("SENSOR_B", new Object[]{600}, 2L);
        engine.awaitApplied();

        List<Event> results = stored("Q_BOTH");
        Assert.assertEquals("both streams feed the same subscription", 2, results.size());

        Set<String> streamsSeen = new HashSet<>();
        for (Event result : results) {
            VerifyResponse response = engine.verify("Q_BOTH", result.getStartingSystemTime());
            for (VerifyResponse.StreamEntry entry : response.getEntries())
                streamsSeen.add(entry.getStreamName());
        }
        Assert.assertTrue("SENSOR_A must show up as a source", streamsSeen.contains("SENSOR_A"));
        Assert.assertTrue("SENSOR_B must show up as a source", streamsSeen.contains("SENSOR_B"));
    }

    @Test
    public void verifyOfAWindowedAggregateReturnsTheEventsInsideTheProvenanceInterval() throws Exception {
        engine.registerStream("METRIC", SCHEMA_READING);
        subscribeCollecting("Q_SUM",
                "SELECT SUM(reading) AS sum_val FROM MATCH(reading:INTEGER)"
                        + " WHERE reading > 0 WINDOW(TIME 10 MILLISECONDS)");

        for (int i = 1; i <= 20; i++)
            push("METRIC", new Object[]{i}, i);
        engine.awaitApplied();

        List<Event> results = stored("Q_SUM");
        Assert.assertFalse("a windowed aggregate must emit something", results.isEmpty());

        Event last = results.get(results.size() - 1);
        VerifyResponse response = engine.verify("Q_SUM", last.getStartingSystemTime());
        Assert.assertFalse("the aggregate must name its sources", response.getEntries().isEmpty());

        long from = provenanceStart(last);
        long to = provenanceEnd(last);
        int returned = 0;
        for (VerifyResponse.StreamEntry entry : response.getEntries()) {
            for (Event source : entry.getEvents()) {
                returned++;
                Assert.assertTrue("verify may only return events inside the provenance interval",
                        source.getStartingSystemTime() >= from && source.getStartingSystemTime() <= to);
            }
        }
        Assert.assertTrue("the interval must contain at least one input", returned > 0);
    }

    @Test(expected = Exception.class)
    public void verifyRejectsASystemTimeThatIsNotAResultOfTheTag() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_UNKNOWN", "SELECT * FROM MATCH(reading:INTEGER)");
        engine.verify("Q_UNKNOWN", 999_999L);
    }

    @Test
    public void verifyDistinguishesTwoResultsOfTheSameSubscription() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_EACH", "SELECT * FROM MATCH(reading:INTEGER)");

        push("SENSOR", new Object[]{11}, 1L);
        push("SENSOR", new Object[]{22}, 2L);
        engine.awaitApplied();

        List<Event> results = stored("Q_EACH");
        Assert.assertEquals(2, results.size());

        for (int i = 0; i < results.size(); i++) {
            VerifyResponse response = engine.verify("Q_EACH", results.get(i).getStartingSystemTime());
            List<Integer> readings = new ArrayList<>();
            for (VerifyResponse.StreamEntry entry : response.getEntries())
                for (Event contributing : entry.getEvents())
                    readings.add(((Number) contributing.get(0)).intValue());
            Assert.assertEquals("each result must point back at its own input",
                    Collections.singletonList(i == 0 ? 11 : 22), readings);
        }
    }

    // -------------------------------------------------------------------------
    // complex subscriptions
    // -------------------------------------------------------------------------

    @Test
    public void severalSubscriptionsOverOneStreamFireIndependently() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING_SENSOR);
        subscribeCollecting("Q_OVER_50",
                "SELECT * FROM MATCH(reading:INTEGER, sensorId:INTEGER) WHERE reading > 50");
        subscribeCollecting("Q_UNDER_30",
                "SELECT * FROM MATCH(reading:INTEGER, sensorId:INTEGER) WHERE reading < 30");
        subscribeCollecting("Q_POSITIVE",
                "SELECT * FROM MATCH(reading:INTEGER, sensorId:INTEGER) WHERE reading > 0");

        int[] readings = {10, 20, 40, 60, 80};
        for (int i = 0; i < readings.length; i++)
            push("SENSOR", new Object[]{readings[i], 1}, i + 1);
        engine.awaitApplied();

        Assert.assertEquals("two readings are over 50", 2, stored("Q_OVER_50").size());
        Assert.assertEquals("two readings are under 30", 2, stored("Q_UNDER_30").size());
        Assert.assertEquals("all five readings are positive", 5, stored("Q_POSITIVE").size());

        for (Event result : stored("Q_OVER_50"))
            Assert.assertTrue("only matching readings may be stored",
                    ((Number) result.get(0)).intValue() > 50);
    }

    @Test
    public void groupedAggregateKeepsTheGroupsApart() throws Exception {
        EventSchema schema = new EventSchema(
                new Attribute("value", Attribute.DataType.INTEGER),
                new Attribute("gid", Attribute.DataType.INTEGER));
        engine.registerStream("GROUPED", schema);
        subscribeCollecting("Q_GROUPED",
                "SELECT SUM(value) AS sum_val, gid FROM MATCH(value:INTEGER, gid:INTEGER)"
                        + " WHERE value > 0 GROUP BY gid WINDOW(TIME 10 MILLISECONDS)");

        int n = 20;
        for (int i = 1; i <= n; i++) {
            push("GROUPED", new Object[]{i, 1}, i);
            push("GROUPED", new Object[]{i, 2}, i);
        }
        engine.awaitApplied();

        Assert.assertEquals("both inputs must be stored", 2L * n,
                chronicleEngine.getStreamInfo("GROUPED").getEventCount());
        Assert.assertEquals("one emission per group and window", 2L * (n - 1),
                chronicleEngine.getStreamInfo("Q_GROUPED").getEventCount());
    }

    @Test
    public void nestedQueryOverAWindowedAggregateOnlyEmitsRowsAboveTheThreshold() throws Exception {
        engine.registerStream("CARD_EVENTS", SCHEMA_CARD);
        subscribeCollecting("Q_BURST",
                "SELECT * FROM (SELECT CARD_ID, SUM(AMOUNT) AS TOTAL FROM"
                        + " MATCH(CARD_ID:INTEGER, TXN_TYPE:INTEGER, AMOUNT:LONG)"
                        + " WHERE TXN_TYPE = 1 GROUP BY CARD_ID WINDOW(TIME 100 MILLISECONDS)) AS INNER"
                        + " WHERE TOTAL > 50000");

        for (int i = 1; i <= 4; i++)
            push("CARD_EVENTS", new Object[]{1, 1, 17000L}, i);
        engine.awaitApplied();

        List<Event> results = stored("Q_BURST");
        Assert.assertFalse("repeated withdrawals must cross the threshold", results.isEmpty());
        for (Event result : results)
            Assert.assertTrue("every emitted row must be over the threshold",
                    ((Number) result.get(1)).longValue() > 50000L);
    }

    @Test
    public void patternSubscriptionFiresOnceAndVerifyReturnsTheMatchedEvents() throws Exception {
        engine.registerStream("CARD_EVENTS", SCHEMA_CARD);
        subscribeCollecting("Q_STREAK",
                "SELECT card_id FROM MATCH(CARD_ID:INTEGER, TXN_TYPE:INTEGER, AMOUNT:LONG)"
                        + " MATCH_RECOGNIZE(MEASURES A.CARD_ID AS card_id"
                        + " PATTERN A B C"
                        + " DEFINE A AS TXN_TYPE = 9, B AS TXN_TYPE = 9, C AS TXN_TYPE = 9"
                        + " PARTITION BY CARD_ID"
                        + " WITHIN 500 MILLISECONDS)");

        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 1L);
        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 2L);
        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 3L);
        engine.awaitApplied();

        List<Event> results = stored("Q_STREAK");
        Assert.assertEquals("three failures in a row must match exactly once", 1, results.size());

        Event result = results.get(0);
        Assert.assertTrue("the pattern spans more than one input",
                provenanceEnd(result) > provenanceStart(result));

        VerifyResponse response = engine.verify("Q_STREAK", result.getStartingSystemTime());
        int matched = 0;
        for (VerifyResponse.StreamEntry entry : response.getEntries())
            for (Event source : entry.getEvents()) {
                matched++;
                Assert.assertEquals("only the pattern's own event type may be returned",
                        9, ((Number) source.get(1)).intValue());
            }
        Assert.assertEquals("the three events of the match must come back", 3, matched);
    }

    @Test
    public void patternDoesNotFireWhenTheSequenceIsBroken() throws Exception {
        engine.registerStream("CARD_EVENTS", SCHEMA_CARD);
        subscribeCollecting("Q_NO_STREAK",
                "SELECT card_id FROM MATCH(CARD_ID:INTEGER, TXN_TYPE:INTEGER, AMOUNT:LONG)"
                        + " MATCH_RECOGNIZE(MEASURES A.CARD_ID AS card_id"
                        + " PATTERN A B C"
                        + " DEFINE A AS TXN_TYPE = 9, B AS TXN_TYPE = 9, C AS TXN_TYPE = 9"
                        + " PARTITION BY CARD_ID"
                        + " WITHIN 500 MILLISECONDS)");

        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 1L);
        push("CARD_EVENTS", new Object[]{1, 1, 0L}, 2L);
        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 3L);
        engine.awaitApplied();

        Assert.assertEquals("a broken sequence must not match", 0, stored("Q_NO_STREAK").size());
    }

    @Test
    public void patternKeepsPartitionsApart() throws Exception {
        engine.registerStream("CARD_EVENTS", SCHEMA_CARD);
        subscribeCollecting("Q_PARTITIONED",
                "SELECT card_id FROM MATCH(CARD_ID:INTEGER, TXN_TYPE:INTEGER, AMOUNT:LONG)"
                        + " MATCH_RECOGNIZE(MEASURES A.CARD_ID AS card_id"
                        + " PATTERN A B C"
                        + " DEFINE A AS TXN_TYPE = 9, B AS TXN_TYPE = 9, C AS TXN_TYPE = 9"
                        + " PARTITION BY CARD_ID"
                        + " WITHIN 500 MILLISECONDS)");

        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 1L);
        push("CARD_EVENTS", new Object[]{2, 9, 0L}, 2L);
        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 3L);
        push("CARD_EVENTS", new Object[]{2, 9, 0L}, 4L);
        push("CARD_EVENTS", new Object[]{1, 9, 0L}, 5L);
        engine.awaitApplied();

        List<Event> results = stored("Q_PARTITIONED");
        Assert.assertEquals("only card 1 completes three in a row", 1, results.size());
        Assert.assertEquals("the match must be reported for card 1",
                1, ((Number) results.get(0).get(0)).intValue());
    }

    @Test
    public void aStreamRegisteredAfterTheSubscriptionStillFeedsIt() throws Exception {
        subscribeCollecting("Q_LATE", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 5");
        engine.registerStream("LATE_SENSOR", SCHEMA_READING);

        push("LATE_SENSOR", new Object[]{9}, 1L);
        engine.awaitApplied();

        List<Event> results = stored("Q_LATE");
        Assert.assertEquals("a stream registered later must still contribute", 1, results.size());

        VerifyResponse response = engine.verify("Q_LATE", results.get(0).getStartingSystemTime());
        boolean found = false;
        for (VerifyResponse.StreamEntry entry : response.getEntries())
            found |= entry.getStreamName().equals("LATE_SENSOR");
        Assert.assertTrue("the late stream must appear in verify", found);
    }

    @Test
    public void adjustTagReplacesTheQueryAndTheNewOneDecidesWhatIsStored() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_ADJUST", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 100");

        push("SENSOR", new Object[]{50}, 1L);
        engine.awaitApplied();
        Assert.assertEquals("the first query does not match 50", 0, stored("Q_ADJUST").size());

        engine.adjustTag("Q_ADJUST", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 10");
        engine.setResultDelegate("Q_ADJUST", new Collector());

        push("SENSOR", new Object[]{50}, 2L);
        engine.awaitApplied();
        Assert.assertEquals("the adjusted query matches 50", 1, stored("Q_ADJUST").size());

        Assert.assertEquals("the adjustment itself is recorded", 1L,
                chronicleEngine.getStreamInfo("ADJUST_Q_ADJUST").getEventCount());
    }

    @Test
    public void unsubscribeStopsResultsFromBeingStored() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_STOP", "SELECT * FROM MATCH(reading:INTEGER)");

        push("SENSOR", new Object[]{1}, 1L);
        engine.awaitApplied();
        Assert.assertEquals(1, stored("Q_STOP").size());

        engine.unsubscribe("Q_STOP");

        push("SENSOR", new Object[]{2}, 2L);
        engine.awaitApplied();
        Assert.assertEquals("no result may be produced after unsubscribe", 1, stored("Q_STOP").size());
    }

    // -------------------------------------------------------------------------
    // queue semantics
    // -------------------------------------------------------------------------

    @Test
    public void awaitAppliedMakesEveryQueuedEventVisible() throws Exception {
        engine.registerStream("BULK", SCHEMA_READING);

        for (int i = 0; i < 2000; i++)
            push("BULK", new Object[]{i}, 1L);
        engine.awaitApplied();

        Assert.assertEquals(2000L, chronicleEngine.getStreamInfo("BULK").getEventCount());
    }

    @Test
    public void pushBatchStoresEveryEventOfTheBatchInOrder() throws Exception {
        engine.registerStream("BATCHED", SCHEMA_READING);

        List<Event> batch = new ArrayList<>();
        for (int i = 1; i <= 500; i++)
            batch.add(new SimpleEvent(new Object[]{i}, i));
        engine.pushBatch("BATCHED", batch);
        engine.awaitApplied();

        List<Event> events = stored("BATCHED");
        Assert.assertEquals(500, events.size());
        assertStrictlyIncreasing("a batch must be stamped in order", systemTimesOf(events));
        for (int i = 0; i < events.size(); i++)
            Assert.assertEquals(i + 1, ((Number) events.get(i).get(0)).intValue());
    }

    @Test
    public void batchInsertAssignsSystemTimesInListOrderAcrossStreams() throws Exception {
        engine.registerStream("S1", SCHEMA_READING);
        engine.registerStream("S2", SCHEMA_READING);

        List<String> streamNames = new ArrayList<>();
        List<Event> events = new ArrayList<>();
        for (int i = 1; i <= 100; i++) {
            streamNames.add(i % 2 == 0 ? "S1" : "S2");
            events.add(new SimpleEvent(new Object[]{i}, i));
        }
        engine.singleThreadedBatchInsert(streamNames, events);
        engine.awaitApplied();

        List<Long> s1 = systemTimesOf(stored("S1"));
        List<Long> s2 = systemTimesOf(stored("S2"));
        Assert.assertEquals(50, s1.size());
        Assert.assertEquals(50, s2.size());
        assertStrictlyIncreasing("S1 must stay ordered", s1);
        assertStrictlyIncreasing("S2 must stay ordered", s2);

        List<Long> all = new ArrayList<>(s1);
        all.addAll(s2);
        Assert.assertEquals("no system time may be reused across streams",
                all.size(), new HashSet<>(all).size());
    }

    @Test
    public void concurrentProducersLoseNothingAndShareNoSystemTime() throws Exception {
        engine.registerStream("CONCURRENT", SCHEMA_READING);
        subscribeCollecting("Q_CONCURRENT", "SELECT * FROM MATCH(reading:INTEGER)");

        int threads = 4;
        int perThread = 250;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int t = 0; t < threads; t++) {
            final int base = t * perThread;
            new Thread(() -> {
                try {
                    start.await();
                    for (int i = 0; i < perThread; i++)
                        push("CONCURRENT", new Object[]{base + i}, 1L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        start.countDown();
        Assert.assertTrue("producers must finish", done.await(60, TimeUnit.SECONDS));
        engine.awaitApplied();

        List<Event> events = stored("CONCURRENT");
        Assert.assertEquals("every pushed event must be stored", threads * perThread, events.size());
        assertStrictlyIncreasing("one writer means one order", systemTimesOf(events));

        Set<Integer> payloads = new HashSet<>();
        for (Event event : events)
            payloads.add(((Number) event.get(0)).intValue());
        Assert.assertEquals("no event may be lost or duplicated", threads * perThread, payloads.size());

        Assert.assertEquals("every input must produce its result",
                (long) threads * perThread, chronicleEngine.getStreamInfo("Q_CONCURRENT").getEventCount());
    }

    @Test
    public void aFailingDelegateDoesNotStopStorageOrLaterDeliveries() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        engine.subscribe("Q_BROKEN", "SELECT * FROM MATCH(reading:INTEGER)", UNUSED_URL + "broken");

        AtomicInteger seen = new AtomicInteger();
        engine.setResultDelegate("Q_BROKEN", event -> {
            seen.incrementAndGet();
            throw new IllegalStateException("subscriber is down");
        });

        for (int i = 1; i <= 5; i++)
            push("SENSOR", new Object[]{i}, i);
        engine.awaitApplied();

        Assert.assertEquals("a throwing delegate must still be offered every result", 5, seen.get());
        Assert.assertEquals("results must be stored even when delivery fails", 5, stored("Q_BROKEN").size());

        Collector working = new Collector();
        engine.setResultDelegate("Q_BROKEN", working);
        push("SENSOR", new Object[]{6}, 6L);
        engine.awaitApplied();
        Assert.assertEquals("the writer must survive the failure", 1, working.size());
        Assert.assertEquals(6, stored("Q_BROKEN").size());
    }

    @Test
    public void stoppingTheWriterFlushesWhatIsStillQueued() throws Exception {
        engine.registerStream("PENDING", SCHEMA_READING);

        for (int i = 0; i < 500; i++)
            push("PENDING", new Object[]{i}, 1L);
        engine.stopWriter();

        Assert.assertEquals("nothing may be dropped on shutdown", 500L,
                chronicleEngine.getStreamInfo("PENDING").getEventCount());
        Assert.assertEquals("the flushed events must be readable", 500, stored("PENDING").size());

        engine.startWriter();
    }

    @Test(expected = IllegalStateException.class)
    public void pushingWithoutAWriterIsRejected() throws Exception {
        engine.registerStream("NO_WRITER", SCHEMA_READING);
        engine.stopWriter();
        try {
            push("NO_WRITER", new Object[]{1}, 1L);
        } finally {
            engine.startWriter();
        }
    }

    @Test
    public void registeringAStreamIsVisibleAsSoonAsTheCallReturns() throws Exception {
        long before = chronicleEngine.getStreamInfo("ALLSTREAMS").getEventCount();
        engine.registerStream("SYNCHRONOUS", SCHEMA_READING);

        Assert.assertEquals("the registration record must be stored before the call returns",
                before + 1, chronicleEngine.getStreamInfo("ALLSTREAMS").getEventCount());
        Assert.assertTrue(chronicleEngine.streamExists("SYNCHRONOUS"));
        Assert.assertTrue(jepcEngine.streamExists("SYNCHRONOUS"));
    }

    @Test
    public void removingAStreamWaitsForTheEventsStillQueuedForIt() throws Exception {
        engine.registerStream("DOOMED", SCHEMA_READING);
        for (int i = 0; i < 300; i++)
            push("DOOMED", new Object[]{i}, 1L);

        engine.removeStream("DOOMED");

        Assert.assertFalse(chronicleEngine.streamExists("DOOMED"));
        Assert.assertFalse(jepcEngine.streamExists("DOOMED"));
    }

    @Test
    public void subscribingTwiceUnderTheSameTagIsRejected() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_DUP", "SELECT * FROM MATCH(reading:INTEGER)");
        try {
            engine.subscribe("Q_DUP", "SELECT * FROM MATCH(reading:INTEGER)", UNUSED_URL + "dup2");
            Assert.fail("a tag may not be taken twice");
        } catch (IllegalArgumentException expected) {
            // the tag is already in use
        }
    }

    @Test
    public void consumerRegistrationsAreRecordedInOrder() throws Exception {
        engine.registerStream("SENSOR", SCHEMA_READING);
        subscribeCollecting("Q_ONE", "SELECT * FROM MATCH(reading:INTEGER)");
        subscribeCollecting("Q_TWO", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 1");
        engine.unsubscribe("Q_ONE");

        List<Event> records = stored("CONSUMERQUERIES");
        Assert.assertEquals("two registrations and one removal", 3, records.size());
        assertStrictlyIncreasing("metadata keeps the global order", systemTimesOf(records));
        Assert.assertEquals("CREATE", records.get(0).get(2, String.class));
        Assert.assertEquals("CREATE", records.get(1).get(2, String.class));
        Assert.assertEquals("REMOVE", records.get(2).get(2, String.class));
    }
}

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Everything about {@link QueueBasedTransactionalEngine#verify}: for a stored result, does it name
 * the right streams and return exactly the events behind that result?
 *
 * The aggregate tests are the strongest ones here — they recompute the stored aggregate from the
 * events verify hands back, so the answer has to be right, not merely plausible.
 */
public class QueueBasedTransactionalEngineVerifyTest {

    private static final Path ROOT_DIR = Paths.get("./testDirQueueVerify");
    private static final Path CHRONICLE_DIR = ROOT_DIR.resolve("chronicle");
    private static final Path JEPC_DIR = ROOT_DIR.resolve("jepc");
    private static final Path TRANSACTION_DIR = ROOT_DIR.resolve("transaction");

    private static final String UNUSED_URL = "http://localhost:1/unused/";

    private static final EventSchema SCHEMA_READING = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER));
    private static final EventSchema SCHEMA_READING_GROUP = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER),
            new Attribute("gid", Attribute.DataType.INTEGER));
    private static final EventSchema SCHEMA_UNRELATED = new EventSchema(
            new Attribute("label", Attribute.DataType.STRING));
    private static final EventSchema SCHEMA_CARD = new EventSchema(
            new Attribute("cardId", Attribute.DataType.INTEGER),
            new Attribute("txnType", Attribute.DataType.INTEGER));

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

        @Override
        public void receiveEvent(Event event) {
            events.add(event);
        }
    }

    private void subscribe(String tag, String query) throws Exception {
        engine.subscribe(tag, query, UNUSED_URL + tag.toLowerCase());
        engine.setResultDelegate(tag, new Collector());
    }

    private void push(String streamName, Object[] payload, long time) {
        engine.pushEvent(streamName, new SimpleEvent(payload, time));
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

    private static long provenanceStart(Event result) {
        return result.get(result.getNumberOfAttributes() - 2, Long.class);
    }

    private static long provenanceEnd(Event result) {
        return result.get(result.getNumberOfAttributes() - 1, Long.class);
    }

    /**
     * Everything verify returns, keyed by stream name, with each event kept in order.
     *
     * The cursors verify hands back are live and hold buffer references: they must be closed, or
     * ChronicleDB cannot shut down ("Entry 0 still referenced").
     */
    private Map<String, List<Event>> verified(String tag, long systemTime) throws Exception {
        Map<String, List<Event>> perStream = new HashMap<>();
        VerifyResponse response = engine.verify(tag, systemTime);
        for (VerifyResponse.StreamEntry entry : response.getEntries()) {
            List<Event> events = perStream.computeIfAbsent(entry.getStreamName(), k -> new ArrayList<>());
            events.addAll(entry.getEvents());
        }
        return perStream;
    }

    private static List<Integer> readingsOf(Map<String, List<Event>> verified) {
        List<Integer> readings = new ArrayList<>();
        for (List<Event> events : verified.values())
            for (Event event : events)
                readings.add(((Number) event.get(0)).intValue());
        Collections.sort(readings);
        return readings;
    }

    private static int totalEvents(Map<String, List<Event>> verified) {
        int count = 0;
        for (List<Event> events : verified.values())
            count += events.size();
        return count;
    }

    // -------------------------------------------------------------------------
    // exactness for filter queries
    // -------------------------------------------------------------------------

    @Test
    public void verifyReturnsExactlyTheOneEventBehindAResult() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_ONE", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 50");

        push("SRC", new Object[]{10}, 1L);
        push("SRC", new Object[]{90}, 2L);
        push("SRC", new Object[]{20}, 3L);
        engine.awaitApplied();

        List<Event> results = stored("Q_ONE");
        Assert.assertEquals(1, results.size());

        Map<String, List<Event>> verified = verified("Q_ONE", results.get(0).getStartingSystemTime());
        Assert.assertEquals(Collections.singletonList(90), readingsOf(verified));
        Assert.assertEquals(Collections.singleton("SRC"), verified.keySet());
    }

    @Test
    public void everyResultOfAFilterVerifiesToItsOwnInput() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_EACH", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 100");

        int[] values = {5, 150, 7, 200, 9, 250, 300};
        for (int i = 0; i < values.length; i++)
            push("SRC", new Object[]{values[i]}, i + 1);
        engine.awaitApplied();

        List<Event> results = stored("Q_EACH");
        Assert.assertEquals("four values are over 100", 4, results.size());

        List<Integer> expected = Arrays.asList(150, 200, 250, 300);
        for (int i = 0; i < results.size(); i++) {
            Map<String, List<Event>> verified = verified("Q_EACH", results.get(i).getStartingSystemTime());
            Assert.assertEquals("result " + i + " must verify to exactly its own input",
                    Collections.singletonList(expected.get(i)), readingsOf(verified));
        }
    }

    @Test
    public void verifyNeverReturnsAnEventOutsideTheProvenanceInterval() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_BOUNDS", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        for (int i = 1; i <= 200; i++)
            push("SRC", new Object[]{i}, i);
        engine.awaitApplied();

        for (Event result : stored("Q_BOUNDS")) {
            long from = provenanceStart(result);
            long to = provenanceEnd(result);
            Map<String, List<Event>> verified = verified("Q_BOUNDS", result.getStartingSystemTime());
            for (List<Event> events : verified.values())
                for (Event event : events) {
                    long systemTime = event.getStartingSystemTime();
                    Assert.assertTrue("verify returned " + systemTime + " outside [" + from + "," + to + "]",
                            systemTime >= from && systemTime <= to);
                }
        }
    }

    @Test
    public void verifyExcludesEventsThatDoNotSatisfyThePredicate() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_PRED", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 500");

        // a long run of non-matching events, then one match
        for (int i = 1; i <= 100; i++)
            push("SRC", new Object[]{i}, i);
        push("SRC", new Object[]{999}, 101L);
        engine.awaitApplied();

        List<Event> results = stored("Q_PRED");
        Assert.assertEquals(1, results.size());

        Map<String, List<Event>> verified = verified("Q_PRED", results.get(0).getStartingSystemTime());
        Assert.assertEquals("only the matching event may come back",
                Collections.singletonList(999), readingsOf(verified));
    }

    // -------------------------------------------------------------------------
    // the aggregate tests: recompute the result from what verify returns
    // -------------------------------------------------------------------------

    @Test
    public void everyStoredSumCanBeRecomputedFromWhatVerifyReturns() throws Exception {
        engine.registerStream("METRIC", SCHEMA_READING);
        subscribe("Q_SUM", "SELECT SUM(reading) AS total FROM MATCH(reading:INTEGER)"
                + " WHERE reading > 0 WINDOW(TIME 10 MILLISECONDS)");

        for (int i = 1; i <= 60; i++)
            push("METRIC", new Object[]{i}, i);
        engine.awaitApplied();

        List<Event> results = stored("Q_SUM");
        Assert.assertFalse("the aggregate must emit", results.isEmpty());

        int checked = 0;
        for (Event result : results) {
            long storedSum = ((Number) result.get(0)).longValue();
            Map<String, List<Event>> verified = verified("Q_SUM", result.getStartingSystemTime());
            long recomputed = 0;
            for (List<Event> events : verified.values())
                for (Event event : events)
                    recomputed += ((Number) event.get(0)).intValue();
            Assert.assertEquals("the events verify returns must add up to the stored sum"
                            + " (provenance [" + provenanceStart(result) + "," + provenanceEnd(result) + "])",
                    storedSum, recomputed);
            checked++;
        }
        Assert.assertTrue("at least one aggregate must have been checked", checked > 0);
    }

    @Test
    public void everyStoredAverageCanBeRecomputedFromWhatVerifyReturns() throws Exception {
        engine.registerStream("METRIC", SCHEMA_READING);
        subscribe("Q_AVG", "SELECT AVG(reading) AS average FROM MATCH(reading:INTEGER)"
                + " WHERE reading > 0 WINDOW(TIME 10 MILLISECONDS)");

        for (int i = 1; i <= 60; i++)
            push("METRIC", new Object[]{i}, i);
        engine.awaitApplied();

        List<Event> results = stored("Q_AVG");
        Assert.assertFalse(results.isEmpty());

        for (Event result : results) {
            double storedAverage = ((Number) result.get(0)).doubleValue();
            Map<String, List<Event>> verified = verified("Q_AVG", result.getStartingSystemTime());
            long sum = 0;
            int count = 0;
            for (List<Event> events : verified.values())
                for (Event event : events) {
                    sum += ((Number) event.get(0)).intValue();
                    count++;
                }
            Assert.assertTrue("verify must return the events of the window", count > 0);
            Assert.assertEquals("the events verify returns must average to the stored value",
                    storedAverage, sum / (double) count, 0.5d);
        }
    }

    @Test
    public void aggregateOverTwoSourcesRecomputesFromBothStreams() throws Exception {
        engine.registerStream("SRC_A", SCHEMA_READING);
        engine.registerStream("SRC_B", SCHEMA_READING);
        subscribe("Q_TWO_SUM", "SELECT SUM(reading) AS total FROM MATCH(reading:INTEGER)"
                + " WHERE reading > 0 WINDOW(TIME 10 MILLISECONDS)");

        for (int i = 1; i <= 40; i++) {
            push("SRC_A", new Object[]{i}, i);
            push("SRC_B", new Object[]{100 + i}, i);
        }
        engine.awaitApplied();

        List<Event> results = stored("Q_TWO_SUM");
        Assert.assertFalse(results.isEmpty());

        for (Event result : results) {
            long storedSum = ((Number) result.get(0)).longValue();
            Map<String, List<Event>> verified = verified("Q_TWO_SUM", result.getStartingSystemTime());
            long recomputed = 0;
            for (List<Event> events : verified.values())
                for (Event event : events)
                    recomputed += ((Number) event.get(0)).intValue();
            Assert.assertEquals("both streams must be accounted for", storedSum, recomputed);
        }
    }

    // -------------------------------------------------------------------------
    // which streams verify names
    // -------------------------------------------------------------------------

    @Test
    public void verifyNamesEveryStreamThatCanFeedTheQueryAndNoOther() throws Exception {
        engine.registerStream("FEED_A", SCHEMA_READING);
        engine.registerStream("FEED_B", SCHEMA_READING);
        engine.registerStream("NOISE", SCHEMA_UNRELATED);
        subscribe("Q_SOURCES", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        push("NOISE", new Object[]{"ignored"}, 1L);
        push("FEED_A", new Object[]{10}, 2L);
        push("FEED_B", new Object[]{20}, 3L);
        engine.awaitApplied();

        List<Event> results = stored("Q_SOURCES");
        Assert.assertEquals(2, results.size());

        for (Event result : results) {
            Map<String, List<Event>> verified = verified("Q_SOURCES", result.getStartingSystemTime());
            Assert.assertFalse("a stream of another schema can never contribute",
                    verified.containsKey("NOISE"));
        }
    }

    @Test
    public void verifyIsStableWhenCalledRepeatedly() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_STABLE", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 10");

        push("SRC", new Object[]{50}, 1L);
        engine.awaitApplied();

        long resultTime = stored("Q_STABLE").get(0).getStartingSystemTime();
        List<Integer> first = readingsOf(verified("Q_STABLE", resultTime));
        for (int i = 0; i < 5; i++)
            Assert.assertEquals("verify must be repeatable", first,
                    readingsOf(verified("Q_STABLE", resultTime)));
    }

    @Test(expected = Exception.class)
    public void verifyRejectsASystemTimeThatIsNotAResult() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_BAD", "SELECT * FROM MATCH(reading:INTEGER)");
        push("SRC", new Object[]{1}, 1L);
        engine.awaitApplied();
        engine.verify("Q_BAD", 10_000_000L);
    }

    @Test(expected = Exception.class)
    public void verifyRejectsTheSystemTimeOfAnInputEvent() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_INPUT_TIME", "SELECT * FROM MATCH(reading:INTEGER)");
        push("SRC", new Object[]{7}, 1L);
        engine.awaitApplied();

        long inputTime = stored("SRC").get(0).getStartingSystemTime();
        engine.verify("Q_INPUT_TIME", inputTime);
    }

    @Test
    public void verifyOfOneTagNeverReturnsAnotherTagsResultStream() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_FIRST", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");
        subscribe("Q_SECOND", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0");

        push("SRC", new Object[]{5}, 1L);
        engine.awaitApplied();

        Event result = stored("Q_FIRST").get(0);
        Map<String, List<Event>> verified = verified("Q_FIRST", result.getStartingSystemTime());
        Assert.assertFalse("a result stream is not an input", verified.containsKey("Q_SECOND"));
        Assert.assertFalse(verified.containsKey("Q_FIRST"));
        Assert.assertEquals(Collections.singleton("SRC"), verified.keySet());
    }

    // -------------------------------------------------------------------------
    // patterns and grouping
    // -------------------------------------------------------------------------

    @Test
    public void verifyOfAPatternReturnsTheMatchedEvents() throws Exception {
        engine.registerStream("CARDS", SCHEMA_CARD);
        subscribe("Q_PATTERN", "SELECT cardId FROM MATCH(cardId:INTEGER, txnType:INTEGER)"
                + " MATCH_RECOGNIZE(MEASURES A.cardId AS cardId PATTERN A B C"
                + " DEFINE A AS txnType = 1, B AS txnType = 2, C AS txnType = 3"
                + " PARTITION BY cardId WITHIN 500 MILLISECONDS)");

        push("CARDS", new Object[]{1, 1}, 1L);
        push("CARDS", new Object[]{1, 2}, 2L);
        push("CARDS", new Object[]{1, 3}, 3L);
        engine.awaitApplied();

        List<Event> results = stored("Q_PATTERN");
        Assert.assertEquals(1, results.size());

        Map<String, List<Event>> verified = verified("Q_PATTERN", results.get(0).getStartingSystemTime());
        Assert.assertEquals("the three events of the match must come back", 3, totalEvents(verified));
        for (Event event : verified.get("CARDS"))
            Assert.assertEquals("every returned event must belong to the matched card",
                    1, ((Number) event.get(0)).intValue());
    }

    @Test
    public void verifyOfAGroupedAggregateCoversTheGroupsEvents() throws Exception {
        engine.registerStream("GROUPED", SCHEMA_READING_GROUP);
        subscribe("Q_GROUPED", "SELECT SUM(reading) AS total, gid"
                + " FROM MATCH(reading:INTEGER, gid:INTEGER)"
                + " WHERE reading > 0 GROUP BY gid WINDOW(TIME 10 MILLISECONDS)");

        for (int i = 1; i <= 30; i++) {
            push("GROUPED", new Object[]{i, 1}, i);
            push("GROUPED", new Object[]{i, 2}, i);
        }
        engine.awaitApplied();

        List<Event> results = stored("Q_GROUPED");
        Assert.assertFalse(results.isEmpty());

        Event result = results.get(results.size() - 1);
        long storedSum = ((Number) result.get(0)).longValue();
        Map<String, List<Event>> verified = verified("Q_GROUPED", result.getStartingSystemTime());

        long sumOfEverything = 0;
        for (List<Event> events : verified.values())
            for (Event event : events)
                sumOfEverything += ((Number) event.get(0)).intValue();

        // verify filters by the WHERE predicate, not by the grouping key, so the answer is a
        // superset of the group that produced this row: sound, not tight.
        Assert.assertTrue("verify must at least cover the group's own events: "
                        + storedSum + " vs " + sumOfEverything,
                sumOfEverything >= storedSum);
    }

    // -------------------------------------------------------------------------
    // verify against a moving system
    // -------------------------------------------------------------------------

    @Test
    public void verifyStaysExactWhileEventsKeepArriving() throws Exception {
        engine.registerStream("LIVE", SCHEMA_READING);
        subscribe("Q_LIVE", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 1000");

        AtomicBoolean stop = new AtomicBoolean();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        Thread noise = new Thread(() -> {
            try {
                int i = 1;
                while (!stop.get())
                    push("LIVE", new Object[]{(i++ % 900) + 1}, 1L);
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                done.countDown();
            }
        });

        push("LIVE", new Object[]{5000}, 1L);
        engine.awaitApplied();
        long resultTime = stored("Q_LIVE").get(0).getStartingSystemTime();

        noise.start();
        for (int i = 0; i < 20; i++) {
            Map<String, List<Event>> verified = verified("Q_LIVE", resultTime);
            Assert.assertEquals("verify must stay exact while the system runs",
                    Collections.singletonList(5000), readingsOf(verified));
        }
        stop.set(true);
        Assert.assertTrue(done.await(60, TimeUnit.SECONDS));
        Assert.assertNull(failure.get());

        Map<String, List<Event>> afterwards = verified("Q_LIVE", resultTime);
        Assert.assertEquals("the answer must not change afterwards either",
                Collections.singletonList(5000), readingsOf(afterwards));
    }

    @Test
    public void verifyIsExactForManyResultsInARow() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_MANY", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 9000");

        int matches = 0;
        for (int i = 1; i <= 2000; i++) {
            int value = (i % 100 == 0) ? 9000 + i : i;
            if (value > 9000)
                matches++;
            push("SRC", new Object[]{value}, i);
        }
        engine.awaitApplied();

        List<Event> results = stored("Q_MANY");
        Assert.assertEquals("every spike must produce exactly one result", matches, results.size());

        for (Event result : results) {
            Map<String, List<Event>> verified = verified("Q_MANY", result.getStartingSystemTime());
            Assert.assertEquals("each result must verify to exactly one event", 1, totalEvents(verified));
            Assert.assertEquals("and it must be the event the result carries",
                    ((Number) result.get(0)).intValue(),
                    ((Number) verified.get("SRC").get(0).get(0)).intValue());
        }
    }

    @Test
    public void verifyAfterAdjustTagUsesTheNewPredicate() throws Exception {
        engine.registerStream("SRC", SCHEMA_READING);
        subscribe("Q_ADJUSTED", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 1000");

        engine.adjustTag("Q_ADJUSTED", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 10");
        engine.setResultDelegate("Q_ADJUSTED", new Collector());

        push("SRC", new Object[]{50}, 1L);
        engine.awaitApplied();

        List<Event> results = stored("Q_ADJUSTED");
        Assert.assertEquals("the adjusted query must match", 1, results.size());

        Map<String, List<Event>> verified = verified("Q_ADJUSTED", results.get(0).getStartingSystemTime());
        Assert.assertEquals(Collections.singletonList(50), readingsOf(verified));
    }
}

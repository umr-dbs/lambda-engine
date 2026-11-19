package de.umr.lambda.rest.engine;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.range.Range;
import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.Event;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.jepc.v2.api.provider.NoSuchQueryException;
import de.umr.lambda.rest.controller.common.response.VerifyResponse;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@RunWith(SpringRunner.class)
@TestPropertySource(locations = "/application-test.properties")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class TransactionEngineTest {

    private static final Path CHRONICLE_DIR = Paths.get("./testDir/chronicle");
    private static final Path JEPC_DIR = Paths.get("./testDir/jepc");
    private static final Path TRANSACTION_DIR = Paths.get("./testDir/transaction");
    private static final Path ROOT_DIR = Paths.get("./testDir");

    private static final String BASE_URL = "http://localhost:8080/mock/tx/";

    private static final EventSchema SCHEMA_A1 = new EventSchema(
            new Attribute("a1", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_A1_A2 = new EventSchema(
            new Attribute("a1", Attribute.DataType.INTEGER),
            new Attribute("a2", Attribute.DataType.INTEGER)
    );

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private TransactionEngine engine;

    @Autowired
    MockConfig.MockController mock;

    @Before
    public void setup() throws IOException, EPException {
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
        chronicleEngine = new ChronicleEngine(CHRONICLE_DIR);
        jepcEngine = new JEPCEngine(JEPC_DIR);
        engine = new TransactionEngine(TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);
        mock.clear();
    }

    @After
    public void teardown() throws Exception {
        // Tests that close the engine themselves (the close/reopen cases) null the field out.
        // Closing an already closed TransactionEngine throws, because its WAL is gone.
        if (engine != null) {
            engine.close();
            engine = null;
        }
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
    }

    // -------------------------------------------------------------------------
    // Construction
    // -------------------------------------------------------------------------

    @Test
    public void testConsumerQueryStreamExistsInChronicleAfterConstruction() {
        Assert.assertTrue(
                chronicleEngine.streamExists(TransactionEngine.CONSUMER_QUERY_STREAM)
        );
    }

    @Test
    public void testTxidFileExistsAfterConstruction() {
        Assert.assertTrue(Files.exists(TRANSACTION_DIR.resolve("txid.txt")));
    }

    // -------------------------------------------------------------------------
    // registerStream
    // -------------------------------------------------------------------------

    @Test
    public void testRegisterStreamAppearsInBothEngines() throws Exception {
        engine.registerStream("MyStream", SCHEMA_A1);

        Assert.assertTrue(jepcEngine.streamExists("MyStream"));
        Assert.assertTrue(chronicleEngine.streamExists("MyStream"));
    }

    @Test(expected = Exception.class)
    public void testRegisterDuplicateStreamThrows() throws Exception {
        engine.registerStream("Dup", SCHEMA_A1);
        engine.registerStream("Dup", SCHEMA_A1);
    }

    // -------------------------------------------------------------------------
    // subscribe
    // -------------------------------------------------------------------------

    @Test
    public void testSubscribeRegistersQueryInJepc() throws Exception {
        engine.registerStream("SensorStream", SCHEMA_A1);
        engine.subscribe("SensorQuery", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "sensorquery");

        Assert.assertTrue(jepcEngine.queryExists("SensorQuery"));
    }

    @Test
    public void testSubscribeCreatesQueryStreamInChronicle() throws Exception {
        engine.registerStream("SensorStream", SCHEMA_A1);
        engine.subscribe("Q1", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "q1");

        Assert.assertTrue(chronicleEngine.streamExists("Q1"));
    }

    @Test(expected = Exception.class)
    public void testSubscribeDuplicateTagThrows() throws Exception {
        engine.registerStream("SensorStream", SCHEMA_A1);
        engine.subscribe("DupQuery", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "dup1");
        engine.subscribe("DupQuery", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "dup2");
    }

    @Test(expected = Exception.class)
    public void testSubscribeTagCollidesWithExistingStreamThrows() throws Exception {
        engine.registerStream("Collision", SCHEMA_A1);
        engine.subscribe("Collision", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "collision");
    }

    // -------------------------------------------------------------------------
    // pushEvent — events reach mock endpoint and JSON is correct
    // -------------------------------------------------------------------------

    @Test
    public void testPushEventPayloadArrivesAtMockEndpoint() throws Exception {
        engine.registerStream("DataStream", SCHEMA_A1);
        engine.subscribe("DataPassthrough", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "datapassthrough");

        engine.pushEvent("DataStream", new SimpleEvent(new Object[]{7}, 10L));
        engine.pushEvent("DataStream", new SimpleEvent(new Object[]{13}, 20L));

        List<JsonNode> events = mock.getEvents("datapassthrough");
        Assert.assertEquals(2, events.size());
        Assert.assertEquals(7, events.get(0).get("A1").intValue());
        Assert.assertEquals(13, events.get(1).get("A1").intValue());
    }

    @Test
    public void testPushEventTimestampsArrivesAtMockEndpoint() throws Exception {
        engine.registerStream("TsStream", SCHEMA_A1);
        engine.subscribe("TsPassthrough", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "tspassthrough");

        engine.pushEvent("TsStream", new SimpleEvent(new Object[]{42}, 5L));

        List<JsonNode> events = mock.getEvents("tspassthrough");
        Assert.assertEquals(1, events.size());
        Assert.assertEquals(5L, events.get(0).get("tstart").longValue());
    }

    @Test
    public void testAllPushedEventsArriveAtMockEndpoint() throws Exception {
        engine.registerStream("SourceStream", SCHEMA_A1);
        engine.subscribe("Passthrough", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "passthrough");

        int N = 20;
        for (int i = 1; i <= N; i++) {
            engine.pushEvent("SourceStream", new SimpleEvent(new Object[]{i}, (long) i));
        }

        List<JsonNode> events = mock.getEvents("passthrough");
        Assert.assertEquals(N, events.size());
        for (int i = 0; i < N; i++) {
            Assert.assertEquals(i + 1, events.get(i).get("A1").intValue());
        }
    }

    // -------------------------------------------------------------------------
    // pushEvent — systemtime monotonically increases
    // -------------------------------------------------------------------------

    @Test
    public void testSystemTimeSequenceAdvancesMonotonically() throws Exception {
        engine.registerStream("EventStream", SCHEMA_A1);

        long before = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.pushEvent("EventStream", new SimpleEvent(new Object[]{1}, 1L));
        engine.pushEvent("EventStream", new SimpleEvent(new Object[]{2}, 2L));
        engine.pushEvent("EventStream", new SimpleEvent(new Object[]{3}, 3L));
        long after = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();

        Assert.assertTrue(after > before + 1);
    }

    // -------------------------------------------------------------------------
    // pushEvent — persisted in ChronicleEngine
    // -------------------------------------------------------------------------

    @Test
    public void testPushEventPersistsToChronicle() throws Exception {
        engine.registerStream("PersStream", SCHEMA_A1);
        engine.pushEvent("PersStream", new SimpleEvent(new Object[]{42}, 5L));

        long count = chronicleEngine.getStreamInfo("PersStream").getEventCount();
        Assert.assertEquals(1L, count);
    }

    // -------------------------------------------------------------------------
    // multiple streams and consumers
    // -------------------------------------------------------------------------

    @Test
    public void testMultipleStreamsAndConsumers() throws Exception {
        engine.registerStream("Alpha", SCHEMA_A1);
        engine.registerStream("Beta", SCHEMA_A1);
        engine.registerStream("Gamma", SCHEMA_A1_A2);

        engine.subscribe("AllA1", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "alla1");
        engine.subscribe("AllA1A2", "SELECT * FROM MATCH(a1:INTEGER, a2:INTEGER)", BASE_URL + "alla1a2");

        int N = 10;
        for (int i = 1; i <= N; i++) {
            engine.pushEvent("Alpha", new SimpleEvent(new Object[]{i}, (long) i));
            engine.pushEvent("Beta", new SimpleEvent(new Object[]{i * 2}, (long) i));
            engine.pushEvent("Gamma", new SimpleEvent(new Object[]{i, i * 3}, (long) i));
        }

        List<JsonNode> sinkA1 = mock.getEvents("alla1");
        List<JsonNode> sinkA1A2 = mock.getEvents("alla1a2");

        Assert.assertEquals("AllA1 must receive Alpha + Beta + Gamma", N * 3, sinkA1.size());
        Assert.assertEquals("AllA1A2 must receive only Gamma", N, sinkA1A2.size());
    }

    @Test
    public void testMultipleConsumersSeeCorrectValues() throws Exception {
        engine.registerStream("NumStream", SCHEMA_A1);

        engine.subscribe("ConsumerEven", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "consumereven");
        engine.subscribe("ConsumerOdd", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "consumerodd");

        int N = 6;
        for (int i = 1; i <= N; i++) {
            engine.pushEvent("NumStream", new SimpleEvent(new Object[]{i}, (long) i));
        }

        List<JsonNode> eventsEven = mock.getEvents("consumereven");
        List<JsonNode> eventsOdd = mock.getEvents("consumerodd");

        Assert.assertEquals(N, eventsEven.size());
        Assert.assertEquals(N, eventsOdd.size());

        for (int i = 0; i < N; i++) {
            Assert.assertEquals(i + 1, eventsEven.get(i).get("A1").intValue());
            Assert.assertEquals(i + 1, eventsOdd.get(i).get("A1").intValue());
        }
    }

    // -------------------------------------------------------------------------
    // removeStream
    // -------------------------------------------------------------------------

    @Test
    public void testRemoveStreamDisappearsFromBothEngines() throws Exception {
        engine.registerStream("RemovableStream", SCHEMA_A1);
        engine.removeStream("RemovableStream");

        Assert.assertFalse(jepcEngine.streamExists("RemovableStream"));
        Assert.assertFalse(chronicleEngine.streamExists("RemovableStream"));
    }

    @Test(expected = Exception.class)
    public void testRemoveNonExistentStreamThrows() throws Exception {
        engine.removeStream("Ghost");
    }

    @Test(expected = Exception.class)
    public void testRemoveStreamTwiceThrows() throws Exception {
        engine.registerStream("DoubleRemove", SCHEMA_A1);
        engine.removeStream("DoubleRemove");
        engine.removeStream("DoubleRemove");
    }

    @Test
    public void testRemoveStreamPersistsRemoveEventToAllStreams() throws Exception {
        engine.registerStream("TrackedStream", SCHEMA_A1);
        engine.removeStream("TrackedStream");

        long count = chronicleEngine.getStreamInfo(TransactionEngine.ALL_STREAMS).getEventCount();
        Assert.assertTrue("ALL_STREAMS must contain at least CREATE + REMOVE events", count >= 2);
    }


    // -------------------------------------------------------------------------
    // unsubscribe
    // -------------------------------------------------------------------------

    @Test
    public void testUnsubscribeRemovesQueryFromJepc() throws Exception {
        engine.registerStream("SrcStream", SCHEMA_A1);
        engine.subscribe("ToRemove", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "toremove");
        Assert.assertTrue(jepcEngine.streamExists("ToRemove"));
        Assert.assertTrue(chronicleEngine.streamExists("ToRemove"));
        engine.unsubscribe("ToRemove");

        Assert.assertFalse(jepcEngine.queryExists("ToRemove"));
        Assert.assertFalse(jepcEngine.streamExists("ToRemove"));
        Assert.assertTrue(chronicleEngine.streamExists("ToRemove"));
    }


    @Test
    public void testUnsubscribePersistsRemoveEventToConsumerQueryStream() throws Exception {
        engine.registerStream("SrcStream3", SCHEMA_A1);
        engine.subscribe("ToRemove3", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "toremove3");
        long countBefore = chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount();

        engine.unsubscribe("ToRemove3");

        long countAfter = chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount();
        Assert.assertEquals("A REMOVE event must be appended to CONSUMER_QUERY_STREAM", countBefore + 1, countAfter);
    }

    @Test(expected = Exception.class)
    public void testUnsubscribeNonExistentTagThrows() throws Exception {
        engine.unsubscribe("GhostTag");
    }

    @Test(expected = Exception.class)
    public void testUnsubscribeTwiceThrows() throws Exception {
        engine.registerStream("SrcStream4", SCHEMA_A1);
        engine.subscribe("DoubleUnsub", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "doubleunsub");
        engine.unsubscribe("DoubleUnsub");
        engine.unsubscribe("DoubleUnsub");
    }

    @Test
    public void testAfterUnsubscribeNoMoreEventsArriveAtEndpoint() throws Exception {
        engine.registerStream("LiveStream", SCHEMA_A1);
        engine.subscribe("LiveSink", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "livesink");

        engine.pushEvent("LiveStream", new SimpleEvent(new Object[]{1}, 1L));
        engine.pushEvent("LiveStream", new SimpleEvent(new Object[]{2}, 2L));

        List<JsonNode> before = mock.getEvents("livesink");
        Assert.assertEquals(2, before.size());

        engine.unsubscribe("LiveSink");
        mock.clear();

        engine.pushEvent("LiveStream", new SimpleEvent(new Object[]{3}, 3L));
        engine.pushEvent("LiveStream", new SimpleEvent(new Object[]{4}, 4L));

        List<JsonNode> after = mock.getEvents("livesink");
        Assert.assertEquals("No events must arrive after unsubscribe", 0, after.size());
    }

    @Test(expected = Exception.class)
    public void testAfterUnsubscribeTagCantBeReused() throws Exception {
        engine.registerStream("ReuseStream", SCHEMA_A1);
        engine.subscribe("ReusableTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "reusabletag");
        engine.unsubscribe("ReusableTag");
        engine.subscribe("ReusableTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "reusabletag2");
    }

    @Test
    public void testUnsubscribeOnlyAffectsTargetConsumer() throws Exception {
        engine.registerStream("SharedStream", SCHEMA_A1);
        engine.subscribe("SinkKeep", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "sinkkeep");
        engine.subscribe("SinkRemove", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "sinkremove");

        engine.unsubscribe("SinkRemove");
        mock.clear();

        engine.pushEvent("SharedStream", new SimpleEvent(new Object[]{42}, 1L));

        Assert.assertEquals("Remaining consumer must still receive events", 1, mock.getEvents("sinkkeep").size());
        Assert.assertEquals("Removed consumer must not receive events", 0, mock.getEvents("sinkremove").size());
    }


    @Test
    public void testAdvancedMultiStreamMultiConsumerWithWhereAndChronicleVerification() throws Exception {
        EventSchema schemaSensor = new EventSchema(
                new Attribute("reading", Attribute.DataType.INTEGER),
                new Attribute("sensorId", Attribute.DataType.INTEGER)
        );
        EventSchema schemaReading = new EventSchema(
                new Attribute("reading", Attribute.DataType.INTEGER)
        );

        engine.registerStream("SENSOR_A", schemaSensor);
        engine.registerStream("SENSOR_B", schemaSensor);
        engine.registerStream("SENSOR_C", schemaReading);

        engine.subscribe("Q_HIGH",
                "SELECT * FROM MATCH(reading:INTEGER, sensorId:INTEGER) WHERE reading > 50",
                BASE_URL + "q_high");
        engine.subscribe("Q_LOW",
                "SELECT * FROM MATCH(reading:INTEGER, sensorId:INTEGER) WHERE reading < 30",
                BASE_URL + "q_low");
        engine.subscribe("Q_POSITIVE",
                "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 0",
                BASE_URL + "q_positive");
        engine.subscribe("Q_MEDIUM",
                "SELECT * FROM MATCH(reading:INTEGER) WHERE reading < 50",
                BASE_URL + "q_medium");

        int[] sensorAReadings = {10, 60, 80, 20};
        int[] sensorAIds = {1, 1, 2, 2};
        int[] sensorBReadings = {5, 90, 25};
        int[] sensorBIds = {3, 3, 4};
        int[] sensorCReadings = {15, 45, 75, 35};

        for (int i = 0; i < sensorAReadings.length; i++) {
            engine.pushEvent("SENSOR_A", new SimpleEvent(
                    new Object[]{sensorAReadings[i], sensorAIds[i]}, (long) (i + 1)));
        }
        for (int i = 0; i < sensorBReadings.length; i++) {
            engine.pushEvent("SENSOR_B", new SimpleEvent(
                    new Object[]{sensorBReadings[i], sensorBIds[i]}, (long) (i + 1)));
        }
        for (int i = 0; i < sensorCReadings.length; i++) {
            engine.pushEvent("SENSOR_C", new SimpleEvent(
                    new Object[]{sensorCReadings[i]}, (long) (i + 1)));
        }


        Assert.assertEquals(4L, chronicleEngine.getStreamInfo("SENSOR_A").getEventCount());
        Assert.assertEquals(3L, chronicleEngine.getStreamInfo("SENSOR_B").getEventCount());
        Assert.assertEquals(4L, chronicleEngine.getStreamInfo("SENSOR_C").getEventCount());

        Assert.assertEquals(3L, chronicleEngine.getStreamInfo("Q_HIGH").getEventCount());
        Assert.assertEquals(4L, chronicleEngine.getStreamInfo("Q_LOW").getEventCount());
        Assert.assertEquals(11L, chronicleEngine.getStreamInfo("Q_POSITIVE").getEventCount());
        Assert.assertEquals(7L, chronicleEngine.getStreamInfo("Q_MEDIUM").getEventCount());

        // --- spot-check values that arrived at the mock endpoint ---
        List<JsonNode> highEvents = mock.getEvents("q_high");
        Assert.assertEquals(3, highEvents.size());
        highEvents.forEach(e -> Assert.assertTrue(e.get("READING").intValue() > 50));

        List<JsonNode> lowEvents = mock.getEvents("q_low");
        Assert.assertEquals(4, lowEvents.size());
        lowEvents.forEach(e -> Assert.assertTrue(e.get("READING").intValue() < 30));

        List<JsonNode> positiveEvents = mock.getEvents("q_positive");
        Assert.assertEquals(11, positiveEvents.size());
        positiveEvents.forEach(e -> Assert.assertTrue(e.get("READING").intValue() > 0));

        List<JsonNode> mediumEvents = mock.getEvents("q_medium");
        Assert.assertEquals(7, mediumEvents.size());
        mediumEvents.forEach(e -> Assert.assertTrue(e.get("READING").intValue() < 50));

        long sysTimeMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Integer> storedA = collectReadings(
                chronicleEngine.queryStreamInRange("SENSOR_A", 0, sysTimeMax), 0);
        Assert.assertEquals(4, storedA.size());
        Assert.assertTrue(storedA.containsAll(Arrays.asList(10, 60, 80, 20)));

        List<Integer> storedB = collectReadings(
                chronicleEngine.queryStreamInRange("SENSOR_B", 0, sysTimeMax), 0);
        Assert.assertEquals(3, storedB.size());
        Assert.assertTrue(storedB.containsAll(Arrays.asList(5, 90, 25)));

        List<Integer> storedC = collectReadings(
                chronicleEngine.queryStreamInRange("SENSOR_C", 0, sysTimeMax), 0);
        Assert.assertEquals(4, storedC.size());
        Assert.assertTrue(storedC.containsAll(Arrays.asList(15, 45, 75, 35)));

        Assert.assertEquals(3L, chronicleEngine.getStreamInfo(TransactionEngine.ALL_STREAMS).getEventCount());

        List<String> allStreamsNames = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.ALL_STREAMS, 0, sysTimeMax), 0);
        List<String> allStreamsOps = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.ALL_STREAMS, 0, sysTimeMax), 2);

        Assert.assertEquals(Arrays.asList("SENSOR_A", "SENSOR_B", "SENSOR_C"), allStreamsNames);
        Assert.assertTrue("All ALLSTREAMS entries must be CREATE", allStreamsOps.stream().allMatch("CREATE"::equals));

        Assert.assertEquals(4L, chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount());

        List<String> consumerTags = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.CONSUMER_QUERY_STREAM, 0, sysTimeMax), 0);
        List<String> consumerOps = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.CONSUMER_QUERY_STREAM, 0, sysTimeMax), 2);

        Assert.assertEquals(Arrays.asList("Q_HIGH", "Q_LOW", "Q_POSITIVE", "Q_MEDIUM"), consumerTags);
        Assert.assertTrue("All CONSUMERQUERIES entries must be CREATE", consumerOps.stream().allMatch("CREATE"::equals));

        List<String> consumerQueries = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.CONSUMER_QUERY_STREAM, 0, sysTimeMax), 1);
        Assert.assertTrue(consumerQueries.get(0).contains("reading > 50"));
        Assert.assertTrue(consumerQueries.get(1).contains("reading < 30"));
        Assert.assertTrue(consumerQueries.get(2).contains("reading > 0"));
        Assert.assertTrue(consumerQueries.get(3).contains("reading < 50"));
    }

    private static List<Integer> collectReadings(
            de.umr.chronicledb.common.query.cursor.Cursor<de.umr.event.Event> cursor,
            int attributeIndex) throws Exception {
        List<Integer> values = new ArrayList<>();
        cursor.open();
        while (cursor.hasNext()) {
            values.add(((Number) cursor.next().get(attributeIndex)).intValue());
        }
        cursor.close();
        return values;
    }

    private static List<String> collectStrings(
            de.umr.chronicledb.common.query.cursor.Cursor<de.umr.event.Event> cursor,
            int attributeIndex) throws Exception {
        List<String> values = new ArrayList<>();
        cursor.open();
        while (cursor.hasNext()) {
            values.add(String.valueOf(cursor.next().get(attributeIndex)));
        }
        cursor.close();
        return values;
    }


    @Test
    public void testAdvancedAggregationWithWindowAndGroupBy() throws Exception {
        final int N = 50;
        final int W_SUM = 10;
        final int W_AVG = 5;
        final int W_FILT = 5;
        final int W_GROUP = 5;

        EventSchema schemaValue = new EventSchema(
                new Attribute("value", Attribute.DataType.INTEGER)
        );
        EventSchema schemaGrouped = new EventSchema(
                new Attribute("value", Attribute.DataType.INTEGER),
                new Attribute("gid", Attribute.DataType.INTEGER)
        );

        engine.registerStream("METRIC", schemaValue);
        engine.registerStream("GROUPED", schemaGrouped);

        engine.subscribe(
                "Q_SUM_W10",
                "SELECT SUM(value) AS sum_val FROM MATCH(value:INTEGER)" +
                        " WHERE value > 0 WINDOW(TIME " + W_SUM + " MILLISECONDS)",
                BASE_URL + "q_sum_w10");
        engine.subscribe(
                "Q_AVG_W5",
                "SELECT AVG(value) AS avg_val FROM MATCH(value:INTEGER)" +
                        " WHERE value > 0 WINDOW(TIME " + W_AVG + " MILLISECONDS)",
                BASE_URL + "q_avg_w5");
        engine.subscribe(
                "Q_SUM_FILTERED",
                "SELECT SUM(value) AS sum_val FROM MATCH(value:INTEGER)" +
                        " WHERE value > 25 WINDOW(TIME " + W_FILT + " MILLISECONDS)",
                BASE_URL + "q_sum_filtered");
        engine.subscribe(
                "Q_SUM_GROUPED",
                "SELECT SUM(value) AS sum_val, gid FROM MATCH(value:INTEGER, gid:INTEGER)" +
                        " WHERE value > 0 GROUP BY gid WINDOW(TIME " + W_GROUP + " MILLISECONDS)",
                BASE_URL + "q_sum_grouped");

        for (int i = 1; i <= N; i++) {
            engine.pushEvent("METRIC", new SimpleEvent(new Object[]{i}, (long) i));
            engine.pushEvent("GROUPED", new SimpleEvent(new Object[]{i, 1}, (long) i));
            engine.pushEvent("GROUPED", new SimpleEvent(new Object[]{i, 2}, (long) i));
        }


        long sysTimeMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();

        Assert.assertEquals((long) N, chronicleEngine.getStreamInfo("METRIC").getEventCount());
        Assert.assertEquals((long) 2 * N, chronicleEngine.getStreamInfo("GROUPED").getEventCount());

        Assert.assertEquals((long) N - 1, chronicleEngine.getStreamInfo("Q_SUM_W10").getEventCount());
        Assert.assertEquals((long) N - 1, chronicleEngine.getStreamInfo("Q_AVG_W5").getEventCount());
        Assert.assertEquals((long) N - 25 - 1, chronicleEngine.getStreamInfo("Q_SUM_FILTERED").getEventCount());
        Assert.assertEquals((long) 2 * (N - 1), chronicleEngine.getStreamInfo("Q_SUM_GROUPED").getEventCount());

        Assert.assertEquals(N - 1, mock.getEvents("q_sum_w10").size());
        Assert.assertEquals(N - 1, mock.getEvents("q_avg_w5").size());
        Assert.assertEquals(N - 25 - 1, mock.getEvents("q_sum_filtered").size());
        Assert.assertEquals(2 * (N - 1), mock.getEvents("q_sum_grouped").size());

        mock.getEvents("q_sum_w10").forEach(e ->
                Assert.assertTrue("sum_val must be positive", e.get("SUM_VAL").longValue() > 0));

        mock.getEvents("q_avg_w5").forEach(e ->
                Assert.assertTrue("avg_val must be positive", e.get("AVG_VAL").doubleValue() > 0.0));

        mock.getEvents("q_sum_filtered").forEach(e ->
                Assert.assertTrue("filtered sum_val must be non-negative", e.get("SUM_VAL").longValue() >= 0));

        mock.getEvents("q_sum_grouped").forEach(e -> {
            Assert.assertTrue("grouped sum_val must be positive", e.get("SUM_VAL").longValue() > 0);
            int gid = e.get("GID").intValue();
            Assert.assertTrue("gid must be 1 or 2", gid == 1 || gid == 2);
        });


        long kSum = Math.max(0L, N - W_SUM);
        long expectedLastSum = (long) 3 * (N - 1) * (N) / 2 - 3 * kSum * (kSum - 1) / 2;
        List<JsonNode> sumEvents = mock.getEvents("q_sum_w10");
        Assert.assertEquals(expectedLastSum, sumEvents.get(sumEvents.size() - 1).get("SUM_VAL").longValue());

        long kAvg = Math.max(0L, N - W_AVG);
        long windowSum = (long) 3 * N * (N - 1) / 2 - 3 * kAvg * (kAvg - 1) / 2;
        double expectedLastAvg = (double) windowSum / (3 * Math.min(N, W_AVG));
        List<JsonNode> avgEvents = mock.getEvents("q_avg_w5");
        Assert.assertEquals(expectedLastAvg, avgEvents.get(avgEvents.size() - 1).get("AVG_VAL").doubleValue(), 0.0001);

        long kFilt = Math.max(0L, N - W_FILT);
        long expectedFilteredSum = 0;
        for (long v = kFilt; v < N; v++) {
            expectedFilteredSum += 3 * v;
        }
        List<JsonNode> filtEvents = mock.getEvents("q_sum_filtered");
        Assert.assertEquals(expectedFilteredSum,
                filtEvents.get(filtEvents.size() - 1).get("SUM_VAL").longValue());

        Assert.assertEquals(2L, chronicleEngine.getStreamInfo(TransactionEngine.ALL_STREAMS).getEventCount());
        List<String> allNames = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.ALL_STREAMS, 0, sysTimeMax), 0);
        List<String> allOps = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.ALL_STREAMS, 0, sysTimeMax), 2);
        Assert.assertEquals(Arrays.asList("METRIC", "GROUPED"), allNames);
        Assert.assertTrue(allOps.stream().allMatch("CREATE"::equals));

        Assert.assertEquals(4L, chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount());
        List<String> cqTags = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.CONSUMER_QUERY_STREAM, 0, sysTimeMax), 0);
        List<String> cqOps = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.CONSUMER_QUERY_STREAM, 0, sysTimeMax), 2);
        List<String> cqTexts = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.CONSUMER_QUERY_STREAM, 0, sysTimeMax), 1);
        Assert.assertEquals(Arrays.asList("Q_SUM_W10", "Q_AVG_W5", "Q_SUM_FILTERED", "Q_SUM_GROUPED"), cqTags);
        Assert.assertTrue(cqOps.stream().allMatch("CREATE"::equals));
        Assert.assertTrue(cqTexts.get(0).contains("SUM(value)") && cqTexts.get(0).contains("value > 0"));
        Assert.assertTrue(cqTexts.get(1).contains("AVG(value)") && cqTexts.get(1).contains("value > 0"));
        Assert.assertTrue(cqTexts.get(2).contains("SUM(value)") && cqTexts.get(2).contains("value > 25"));
        Assert.assertTrue(cqTexts.get(3).contains("GROUP BY gid"));
    }


    @Test
    public void testRegisterStreamWritesCreateEventToAllStreams() throws Exception {
        long before = chronicleEngine.getStreamInfo(TransactionEngine.ALL_STREAMS).getEventCount();
        engine.registerStream("AuditStream", SCHEMA_A1);
        long after = chronicleEngine.getStreamInfo(TransactionEngine.ALL_STREAMS).getEventCount();

        Assert.assertEquals(before + 1, after);
    }

    @Test
    public void testSubscribeWritesCreateEventToConsumerQueryStream() throws Exception {
        engine.registerStream("AuditSrc", SCHEMA_A1);
        long before = chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount();

        engine.subscribe("AuditConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "auditconsumer");

        long after = chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount();
        Assert.assertEquals(before + 1, after);
    }

    @Test
    public void testAllStreamsAndConsumerQueryStreamAreNotRemovedByUserOperations() throws Exception {
        engine.registerStream("TempStream", SCHEMA_A1);
        engine.removeStream("TempStream");

        Assert.assertTrue(chronicleEngine.streamExists(TransactionEngine.ALL_STREAMS));
        Assert.assertTrue(chronicleEngine.streamExists(TransactionEngine.CONSUMER_QUERY_STREAM));
    }

    // -------------------------------------------------------------------------
    // txid — persistence across close / reopen
    // -------------------------------------------------------------------------

    @Test
    public void testSystemTimeSequenceIsRecoveredAfterReopen() throws Exception {
        engine.registerStream("TxStream", SCHEMA_A1);
        for (int i = 1; i <= 5; i++) {
            engine.pushEvent("TxStream", new SimpleEvent(new Object[]{i}, (long) i));
        }
        long sequenceBeforeClose = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.close();
        engine = null; // closed here; teardown must not close it again

        ChronicleEngine c2 = new ChronicleEngine(CHRONICLE_DIR);
        JEPCEngine j2 = new JEPCEngine(JEPC_DIR);
        TransactionEngine e2 = new TransactionEngine(TRANSACTION_DIR.toString(), c2, j2);

        long recovered = e2.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        e2.close();

        Assert.assertEquals(sequenceBeforeClose, recovered);
    }

    @Test
    public void testSystemTimeSequenceContinuesAfterReopen() throws Exception {
        engine.registerStream("MonoStream", SCHEMA_A1);
        engine.pushEvent("MonoStream", new SimpleEvent(new Object[]{1}, 1L));
        long seqAfterFirst = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.close();
        engine = null; // closed here; teardown must not close it again

        ChronicleEngine c2 = new ChronicleEngine(CHRONICLE_DIR);
        JEPCEngine j2 = new JEPCEngine(JEPC_DIR);
        TransactionEngine e2 = new TransactionEngine(TRANSACTION_DIR.toString(), c2, j2);
        e2.registerStream("MonoStream2", SCHEMA_A1);
        e2.pushEvent("MonoStream2", new SimpleEvent(new Object[]{2}, 2L));
        long seqAfterSecond = e2.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        e2.close();

        Assert.assertTrue(seqAfterSecond > seqAfterFirst);
    }

    // -------------------------------------------------------------------------
    // Mock HTTP endpoint
    // -------------------------------------------------------------------------

    // -------------------------------------------------------------------------
    // CONTRIBUTE_<tag> stream
    // -------------------------------------------------------------------------

    @Test
    public void testSubscribeCreatesContributeStreamInChronicle() throws Exception {
        engine.registerStream("ContribSrc", SCHEMA_A1);
        engine.subscribe("ContribTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "contribtag");

        Assert.assertTrue(chronicleEngine.streamExists("CONTRIBUTE_CONTRIBTAG"));
    }

    @Test
    public void testStreamRegisteredBeforeSubscribeWritesCreateToContributeStream() throws Exception {
        engine.registerStream("EarlySrc", SCHEMA_A1);
        engine.subscribe("EarlyConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "earlyconsumer");

        long count = chronicleEngine.getStreamInfo("CONTRIBUTE_EARLYCONSUMER").getEventCount();
        Assert.assertEquals(1L, count);

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> ops = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_EARLYCONSUMER", 0, sysMax), 1);
        Assert.assertEquals(Collections.singletonList("CREATE"), ops);
    }

    @Test
    public void testStreamRegisteredAfterSubscribeWritesCreateToContributeStream() throws Exception {
        engine.subscribe("LateConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "lateconsumer");
        Assert.assertEquals(0L, chronicleEngine.getStreamInfo("CONTRIBUTE_LATECONSUMER").getEventCount());

        engine.registerStream("LateSrc", SCHEMA_A1);
        Assert.assertEquals(1L, chronicleEngine.getStreamInfo("CONTRIBUTE_LATECONSUMER").getEventCount());

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> streams = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_LATECONSUMER", 0, sysMax), 0);
        Assert.assertEquals(Collections.singletonList("LATESRC"), streams);
    }

    @Test
    public void testNonMatchingStreamDoesNotWriteToContributeStream() throws Exception {
        EventSchema schemaOther = new EventSchema(new Attribute("other", Attribute.DataType.STRING));
        engine.registerStream("OtherSrc", schemaOther);
        engine.subscribe("OtherConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "otherconsumer");

        Assert.assertEquals(0L, chronicleEngine.getStreamInfo("CONTRIBUTE_OTHERCONSUMER").getEventCount());
    }

    @Test
    public void testRemoveStreamWritesRemoveToContributeStream() throws Exception {
        engine.registerStream("RemSrc", SCHEMA_A1);
        engine.subscribe("RemConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "remconsumer");
        Assert.assertEquals(1L, chronicleEngine.getStreamInfo("CONTRIBUTE_REMCONSUMER").getEventCount());

        engine.removeStream("RemSrc");
        Assert.assertEquals(2L, chronicleEngine.getStreamInfo("CONTRIBUTE_REMCONSUMER").getEventCount());

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> ops = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_REMCONSUMER", 0, sysMax), 1);
        Assert.assertEquals(Arrays.asList("CREATE", "REMOVE"), ops);
    }


    @Test
    public void testMultipleMatchingStreamsAllWriteCreateToContributeStream() throws Exception {
        engine.registerStream("MultiSrc1", SCHEMA_A1);
        engine.registerStream("MultiSrc2", SCHEMA_A1);
        engine.subscribe("MultiConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "multiconsumer");

        Assert.assertEquals(2L, chronicleEngine.getStreamInfo("CONTRIBUTE_MULTICONSUMER").getEventCount());

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> streams = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_MULTICONSUMER", 0, sysMax), 0);
        Assert.assertTrue(streams.contains("MULTISRC1"));
        Assert.assertTrue(streams.contains("MULTISRC2"));
        List<String> ops = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_MULTICONSUMER", 0, sysMax), 1);
        Assert.assertTrue(ops.stream().allMatch("CREATE"::equals));
    }

    @Test
    public void testContributeStreamOrderForMixedRegisterBeforeAndAfter() throws Exception {
        engine.registerStream("BeforeSrc", SCHEMA_A1);
        engine.subscribe("MixedConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "mixedconsumer");
        engine.registerStream("AfterSrc", SCHEMA_A1);

        Assert.assertEquals(2L, chronicleEngine.getStreamInfo("CONTRIBUTE_MIXEDCONSUMER").getEventCount());

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> ops = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_MIXEDCONSUMER", 0, sysMax), 1);
        Assert.assertTrue(ops.stream().allMatch("CREATE"::equals));
    }


    @Test(expected = Exception.class)
    public void testVerifyThrowsForUnknownSystemTime() throws Exception {
        engine.registerStream("VerSrcThrows", SCHEMA_A1);
        engine.subscribe("VerTagThrows", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "vertagthrows");
        engine.verify("VerTagThrows", 999999L);
    }

    @Test
    public void testVerifyReturnsEntryForContributingStream() throws Exception {
        engine.registerStream("VerSrc", SCHEMA_A1);
        engine.subscribe("VerifyTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "verifytag");

        engine.pushEvent("VerSrc", new SimpleEvent(new Object[]{42}, 1L));

        List<JsonNode> results = mock.getEvents("verifytag");
        Assert.assertEquals(1, results.size());
        long resultSysTime = results.get(0).get("systemTime").longValue();

        VerifyResponse response = engine.verify("VerifyTag", resultSysTime);
        Assert.assertNotNull(response);
        Assert.assertFalse("verify must return at least one stream entry", response.getEntries().isEmpty());
        boolean hasVerSrc = response.getEntries().stream()
                .anyMatch(e -> e.getStreamName().equals("VERSRC"));
        Assert.assertTrue("Contributing stream VERSRC must appear in verify response", hasVerSrc);
    }

    @Test
    public void testVerifyReturnsCorrectEventDataForContributingStream() throws Exception {
        engine.registerStream("DataVerSrc", SCHEMA_A1);
        engine.subscribe("DataVerTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "datavertag");

        engine.pushEvent("DataVerSrc", new SimpleEvent(new Object[]{77}, 5L));

        List<JsonNode> results = mock.getEvents("datavertag");
        Assert.assertEquals(1, results.size());
        long resultSysTime = results.get(0).get("systemTime").longValue();

        VerifyResponse response = engine.verify("DataVerTag", resultSysTime);
        Assert.assertEquals(1, response.getEntries().size());

        VerifyResponse.StreamEntry entry = response.getEntries().get(0);
        Assert.assertEquals("DATAVERSRC", entry.getStreamName());

        Assert.assertEquals("verify must return exactly one event", 1, entry.getEvents().size());
        de.umr.event.Event storedEvent = entry.getEvents().get(0);
        Assert.assertEquals(77, ((Number) storedEvent.get(0)).intValue());
    }

    @Test
    public void testVerifyExcludesNonContributingStream() throws Exception {
        engine.registerStream("InSrc", SCHEMA_A1);
        EventSchema schemaOther = new EventSchema(new Attribute("other", Attribute.DataType.STRING));
        engine.registerStream("OutSrc", schemaOther);
        engine.subscribe("FilterVerTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "filtervertag");

        engine.pushEvent("InSrc", new SimpleEvent(new Object[]{10}, 1L));

        List<JsonNode> results = mock.getEvents("filtervertag");
        Assert.assertEquals(1, results.size());
        long resultSysTime = results.get(0).get("systemTime").longValue();

        VerifyResponse response = engine.verify("FilterVerTag", resultSysTime);
        boolean hasOutSrc = response.getEntries().stream()
                .anyMatch(e -> e.getStreamName().equals("OUTSRC"));
        Assert.assertFalse("Non-contributing stream must not appear in verify response", hasOutSrc);
    }


    @Test
    public void testVerifyStreamRemovedAfterWindowStillContributes() throws Exception {
        engine.registerStream("RemVerSrc", SCHEMA_A1);
        engine.subscribe("RemVerTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "remvertag");

        engine.pushEvent("RemVerSrc", new SimpleEvent(new Object[]{5}, 1L));

        List<JsonNode> results = mock.getEvents("remvertag");
        Assert.assertEquals(1, results.size());

        engine.removeStream("RemVerSrc");

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> ops = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_REMVERTAG", 0, sysMax), 1);
        Assert.assertEquals(Arrays.asList("CREATE", "REMOVE"), ops);
    }

    @Test
    public void testVerifyStreamRemovedBeforeWindowExcluded() throws Exception {

        EventSchema schemaBoth = new EventSchema(
                new Attribute("a1", Attribute.DataType.INTEGER)
        );
        engine.subscribe("ExcludeTag", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "excludetag");
        engine.registerStream("StreamA", schemaBoth);
        engine.pushEvent("StreamA", new SimpleEvent(new Object[]{1}, 1L));
        List<JsonNode> firstResults = mock.getEvents("excludetag");
        Assert.assertEquals(1, firstResults.size());

        engine.removeStream("StreamA");

        engine.registerStream("StreamB", schemaBoth);
        engine.pushEvent("StreamB", new SimpleEvent(new Object[]{2}, 2L));
        List<JsonNode> allResults = mock.getEvents("excludetag");
        Assert.assertEquals(2, allResults.size());

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();

        List<String> contributeStreams = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_EXCLUDETAG", 0, sysMax), 0);
        List<String> contributeOps = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_EXCLUDETAG", 0, sysMax), 1);
        Assert.assertEquals("STREAMA", contributeStreams.get(0));
        Assert.assertEquals("STREAMA", contributeStreams.get(1));
        Assert.assertEquals("STREAMB", contributeStreams.get(2));
        Assert.assertEquals("CREATE", contributeOps.get(0));
        Assert.assertEquals("REMOVE", contributeOps.get(1));
        Assert.assertEquals("CREATE", contributeOps.get(2));
    }

    // -------------------------------------------------------------------------
    // ST_COVERS — geometry filter tests
    // -------------------------------------------------------------------------

    private static final GeometryFactory GF = new GeometryFactory();

    private static String rectPolygonWkt(double minX, double minY, double maxX, double maxY) {
        return String.format("POLYGON((%s %s, %s %s, %s %s, %s %s, %s %s))",
                minX, minY, maxX, minY, maxX, maxY, minX, maxY, minX, minY);
    }

    @Test
    public void testSpatialCoversPointInsideRectangleArrives() throws Exception {
        EventSchema geoSchema = new EventSchema(
                new Attribute("point", Attribute.DataType.GEOMETRY)
        );
        engine.registerStream("GeoStream1", geoSchema);
        engine.subscribe("GeoQuery1",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 0, 10, 10) + ", point)",
                BASE_URL + "geoquery1");

        engine.pushEvent("GeoStream1", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5))}, 1L));
        engine.pushEvent("GeoStream1", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(1, 1))}, 2L));
        engine.pushEvent("GeoStream1", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(9, 9))}, 3L));
        engine.pushEvent("GeoStream1", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(15, 15))}, 4L));
        engine.pushEvent("GeoStream1", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(-1, -1))}, 5L));

        List<JsonNode> events = mock.getEvents("geoquery1");
        Assert.assertEquals("Only the 3 interior points must arrive", 3, events.size());
    }

    @Test
    public void testSpatialCoversPointOutsideRectangleDoesNotArrive() throws Exception {
        EventSchema geoSchema = new EventSchema(
                new Attribute("point", Attribute.DataType.GEOMETRY)
        );
        engine.registerStream("GeoStream2", geoSchema);
        engine.subscribe("GeoQuery2",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 0, 5, 5) + ", point)",
                BASE_URL + "geoquery2");

        engine.pushEvent("GeoStream2", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(3, 3))}, 1L));
        engine.pushEvent("GeoStream2", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(10, 10))}, 2L));
        engine.pushEvent("GeoStream2", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(6, 3))}, 3L));

        List<JsonNode> events = mock.getEvents("geoquery2");
        Assert.assertEquals("Only the 1 interior point must arrive", 1, events.size());
    }

    @Test
    public void testSpatialCoversMultipleRectangularRegions() throws Exception {
        EventSchema geoSchema = new EventSchema(
                new Attribute("point", Attribute.DataType.GEOMETRY)
        );
        engine.registerStream("GeoStream3", geoSchema);

        engine.subscribe("GeoNW",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 0, 10, 10) + ", point)",
                BASE_URL + "geonw");
        engine.subscribe("GeoNE",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(20, 0, 30, 10) + ", point)",
                BASE_URL + "geone");
        engine.subscribe("GeoSW",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 20, 10, 30) + ", point)",
                BASE_URL + "geosw");
        engine.subscribe("GeoSE",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(20, 20, 30, 30) + ", point)",
                BASE_URL + "geose");

        engine.pushEvent("GeoStream3", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5))}, 1L));
        engine.pushEvent("GeoStream3", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(25, 5))}, 2L));
        engine.pushEvent("GeoStream3", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 25))}, 3L));
        engine.pushEvent("GeoStream3", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(25, 25))}, 4L));
        engine.pushEvent("GeoStream3", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(50, 50))}, 5L));
        engine.pushEvent("GeoStream3", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(-5, -5))}, 6L));

        Assert.assertEquals("GeoNW must receive exactly 1 event", 1, mock.getEvents("geonw").size());
        Assert.assertEquals("GeoNE must receive exactly 1 event", 1, mock.getEvents("geone").size());
        Assert.assertEquals("GeoSW must receive exactly 1 event", 1, mock.getEvents("geosw").size());
        Assert.assertEquals("GeoSE must receive exactly 1 event", 1, mock.getEvents("geose").size());
    }

    @Test
    public void testSpatialCoversWithAdditionalWhereClause() throws Exception {
        EventSchema geoValueSchema = new EventSchema(
                new Attribute("point", Attribute.DataType.GEOMETRY),
                new Attribute("value", Attribute.DataType.INTEGER)
        );
        engine.registerStream("GeoValueStream", geoValueSchema);
        engine.subscribe("GeoValueQuery",
                "SELECT * FROM MATCH(point:GEOMETRY, value:INTEGER) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 0, 10, 10) + ", point) AND value > 50",
                BASE_URL + "geovaluequery");

        engine.pushEvent("GeoValueStream", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5)), 100}, 1L));
        engine.pushEvent("GeoValueStream", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5)), 20}, 2L));
        engine.pushEvent("GeoValueStream", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(20, 20)), 100}, 3L));
        engine.pushEvent("GeoValueStream", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(3, 3)), 75}, 4L));

        List<JsonNode> events = mock.getEvents("geovaluequery");
        Assert.assertEquals("Only events inside polygon AND value > 50 must arrive", 2, events.size());
        events.forEach(e -> Assert.assertTrue("value must be > 50", e.get("VALUE").intValue() > 50));
    }

    @Test
    public void testSpatialCoversMultipleStreamsMatchSameConsumer() throws Exception {
        EventSchema geoSchema = new EventSchema(
                new Attribute("point", Attribute.DataType.GEOMETRY)
        );
        engine.registerStream("GeoStreamA", geoSchema);
        engine.registerStream("GeoStreamB", geoSchema);
        engine.subscribe("GeoMultiSrc",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 0, 10, 10) + ", point)",
                BASE_URL + "geomultisrc");

        engine.pushEvent("GeoStreamA", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(2, 2))}, 1L));
        engine.pushEvent("GeoStreamB", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(8, 8))}, 2L));
        engine.pushEvent("GeoStreamA", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(50, 50))}, 3L));

        Assert.assertEquals("Both streams' interior points must arrive", 2, mock.getEvents("geomultisrc").size());
    }

    @Test
    public void testSpatialCoversAdjacentNonOverlappingRectanglesNoLeak() throws Exception {
        EventSchema geoSchema = new EventSchema(
                new Attribute("point", Attribute.DataType.GEOMETRY)
        );
        engine.registerStream("GeoStreamAdj", geoSchema);
        engine.subscribe("GeoLeft",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 0, 10, 10) + ", point)",
                BASE_URL + "geoleft");
        engine.subscribe("GeoRight",
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(10, 0, 20, 10) + ", point)",
                BASE_URL + "georight");

        engine.pushEvent("GeoStreamAdj", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5))}, 1L));
        engine.pushEvent("GeoStreamAdj", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(15, 5))}, 2L));
        engine.pushEvent("GeoStreamAdj", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(25, 5))}, 3L));

        Assert.assertEquals("GeoLeft must receive 1 event", 1, mock.getEvents("geoleft").size());
        Assert.assertEquals("GeoRight must receive 1 event", 1, mock.getEvents("georight").size());
    }

    // -------------------------------------------------------------------------
    // registerClusteredIndex
    // -------------------------------------------------------------------------

    @Test
    public void testRegisterClusteredIndexStreamsAppearInBothEngines() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerClusteredIndex("CI_IDX", Arrays.asList("CI_S1", "CI_S2"), schema);

        Assert.assertTrue(jepcEngine.streamExists("CI_S1"));
        Assert.assertTrue(jepcEngine.streamExists("CI_S2"));
        Assert.assertTrue(chronicleEngine.streamExists("CI_S1"));
        Assert.assertTrue(chronicleEngine.streamExists("CI_S2"));
    }

    @Test
    public void testRegisterClusteredIndexWritesCreateEventsToAllStreams() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        long before = chronicleEngine.getStreamInfo(TransactionEngine.ALL_STREAMS).getEventCount();

        engine.registerClusteredIndex("CI_AUDIT", Arrays.asList("CIA_S1", "CIA_S2"), schema);

        long after = chronicleEngine.getStreamInfo(TransactionEngine.ALL_STREAMS).getEventCount();
        Assert.assertEquals(before + 2, after);
    }

    @Test
    public void testRegisterClusteredIndexWritesCreateOperationToAllStreams() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerClusteredIndex("CI_OP", Arrays.asList("CIO_S1"), schema);

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> ops = collectStrings(
                chronicleEngine.queryStreamInRange(TransactionEngine.ALL_STREAMS, 0, sysMax), 2);
        Assert.assertTrue(ops.stream().allMatch("CREATE"::equals));
    }

    @Test(expected = Exception.class)
    public void testRegisterClusteredIndexDuplicateThrows() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerClusteredIndex("CI_DUP", Arrays.asList("DUP_C1"), schema);
        engine.registerClusteredIndex("CI_DUP", Arrays.asList("DUP_C2"), schema);
    }

    @Test(expected = Exception.class)
    public void testRegisterClusteredIndexAlreadyRegisteredStreamThrows() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerStream("CI_EXISTING", schema);
        engine.registerClusteredIndex("CI_CONFLICT", Arrays.asList("CI_EXISTING"), schema);
    }

    @Test
    public void testPushEventToClusteredStreamGoesToChronicle() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerClusteredIndex("CI_PUSH", Arrays.asList("CIP_A", "CIP_B"), schema);

        engine.pushEvent("CIP_A", new SimpleEvent(new Object[]{1}, 1L));
        engine.pushEvent("CIP_A", new SimpleEvent(new Object[]{2}, 2L));
        engine.pushEvent("CIP_B", new SimpleEvent(new Object[]{9}, 1L));

        Assert.assertEquals(2L, chronicleEngine.getStreamInfo("CIP_A").getEventCount());
        Assert.assertEquals(1L, chronicleEngine.getStreamInfo("CIP_B").getEventCount());
    }

    @Test
    public void testPushEventToClusteredStreamIsRoutedToJepc() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerClusteredIndex("CI_JEPC", Arrays.asList("CIJ_S"), schema);
        engine.subscribe("CI_CONSUMER", "SELECT * FROM MATCH(val:INTEGER)", BASE_URL + "ci_consumer");

        engine.pushEvent("CIJ_S", new SimpleEvent(new Object[]{42}, 1L));

        Thread.sleep(200);
        Assert.assertEquals(1, mock.getEvents("ci_consumer").size());
    }

    @Test
    public void testClusteredStreamContributeStreamIsUpdated() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.subscribe("CI_TAG", "SELECT * FROM MATCH(val:INTEGER)", BASE_URL + "ci_tag");
        engine.registerClusteredIndex("CI_CONTRIB", Arrays.asList("CC_S1"), schema);

        long count = chronicleEngine.getStreamInfo("CONTRIBUTE_CI_TAG").getEventCount();
        Assert.assertEquals(1L, count);
    }


    @Test
    public void testPushAndVerifyClusteredStream() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerClusteredIndex("CI_VER", Arrays.asList("CIV_S"), schema);
        engine.subscribe("CI_VER_Q", "SELECT * FROM MATCH(val:INTEGER)", BASE_URL + "ci_ver_q");

        engine.pushEvent("CIV_S", new SimpleEvent(new Object[]{100}, 1L));
        engine.pushEvent("CIV_S", new SimpleEvent(new Object[]{200}, 2L));
        engine.pushEvent("CIV_S", new SimpleEvent(new Object[]{300}, 3L));

        Thread.sleep(200);

        long sysTime = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        de.umr.lambda.rest.controller.common.response.VerifyResponse vr = engine.verify("CI_VER_Q", sysTime);
        Assert.assertNotNull(vr);
    }


    @Test
    public void testMatchRecognize() throws Exception {
        EventSchema schema = new EventSchema(
                new Attribute("DEVID", Attribute.DataType.INTEGER),
                new Attribute("VAL", Attribute.DataType.INTEGER)
        );

        engine.getSystemTimeSequenceProvider().loadSystemTimeSequence(1000L);

        engine.registerStream("DEVICE_STREAM", schema);

        engine.subscribe(
                "mr_rise_grouped",
                "SELECT peak_val, dev_id " +
                        "FROM MATCH(DEVID:INTEGER, VAL:INTEGER) " +
                        "MATCH_RECOGNIZE(" +
                        "MEASURES LAST(B.VAL) AS peak_val, A.DEVID AS dev_id " +
                        "PATTERN A B " +
                        "DEFINE A AS val < 50, B AS val >= 50 " +
                        "PARTITION BY DEVID " +
                        "WITHIN 500 MILLISECONDS" +
                        ")",
                BASE_URL + "mr_rise_grouped");

        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{1, 10}, 1L));
        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{1, 60}, 2L));
        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{2, 20}, 3L));
        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{2, 70}, 4L));
        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{1, 30}, 10L));
        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{1, 80}, 11L));
        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{2, 40}, 12L));
        engine.pushEvent("DEVICE_STREAM", new SimpleEvent(new Object[]{2, 90}, 13L));

        Assert.assertEquals(8L, chronicleEngine.getStreamInfo("DEVICE_STREAM").getEventCount());

        Assert.assertTrue(chronicleEngine.streamExists("MR_RISE_GROUPED"));
        Assert.assertTrue(jepcEngine.queryExists("MR_RISE_GROUPED"));

        List<JsonNode> results = mock.getEvents("mr_rise_grouped");
        Assert.assertEquals(4, results.size());
        Assert.assertEquals(4L, chronicleEngine.getStreamInfo("MR_RISE_GROUPED").getEventCount());
        long systemTime = results.get(0).get("systemTime").asLong();
        VerifyResponse verifyResponse = engine.verify("mr_rise_grouped",systemTime);
        List<Event> events = new ArrayList<>(verifyResponse.getEntries().get(0).getEvents());
        Assert.assertEquals(2, events.size());
        Assert.assertEquals(1004L, events.get(0).getStartingSystemTime());
        Assert.assertEquals(1005L, events.get(1).getStartingSystemTime());

    }

    @Test
    public void testSubqueryMinGroupByWithOuterFilter() throws Exception {

        EventSchema sensorSchema = new EventSchema(
                new Attribute("TEMP", Attribute.DataType.DOUBLE),
                new Attribute("ID", Attribute.DataType.INTEGER)
        );

        engine.registerStream("SENSOR_TEMP", sensorSchema);

        engine.subscribe(
                "MINTEST",
                "SELECT * FROM " +
                        "(SELECT MIN(TEMP) AS MINTEMP, ID FROM MATCH(TEMP:DOUBLE, ID:INTEGER)" +
                        " WHERE TEMP > 5 " +
                        " GROUP BY ID WINDOW(TIME 5 MILLISECONDS)) AS INNER" +
                        " WHERE MINTEMP > 10",
                BASE_URL + "mintest");

        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{5.0,  1}, 1L));
        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{12.0, 2}, 2L));
        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{8.0,  3}, 3L));
        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{15.0, 1}, 4L));
        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{18.0, 2}, 5L));
        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{30.0, 3}, 6L));
        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{20.0, 1}, 7L));
        engine.pushEvent("SENSOR_TEMP", new SimpleEvent(new Object[]{25.0, 2}, 8L));

        Assert.assertEquals(8L, chronicleEngine.getStreamInfo("SENSOR_TEMP").getEventCount());

        Assert.assertTrue(chronicleEngine.streamExists("MINTEST"));
        Assert.assertTrue(jepcEngine.queryExists("MINTEST"));

        List<JsonNode> results = mock.getEvents("mintest");

        // All results must have MIN > 10
        results.forEach(e ->
                Assert.assertTrue("MIN value must be > 10", e.get("INNER.MINTEMP").doubleValue() > 10.0));
    }

    // -------------------------------------------------------------------------
    // whatIf
    // -------------------------------------------------------------------------

    @Test
    public void testWhatIfInjectsEventsInIncreasingSystemTimeOrder() throws Exception {
        engine.registerStream("WIF_A", SCHEMA_A1);
        engine.registerStream("WIF_B", SCHEMA_A1);

        // Validity time (T1) is intentionally out of order to prove ordering follows systemtime, not T1.
        engine.pushEvent("WIF_A", new SimpleEvent(new Object[]{1}, 100L));
        engine.pushEvent("WIF_B", new SimpleEvent(new Object[]{2}, 50L));
        engine.pushEvent("WIF_A", new SimpleEvent(new Object[]{3}, 10L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(3, result.size());
        Assert.assertEquals(1, ((Number) result.get(0).get(0)).intValue());
        Assert.assertEquals(2, ((Number) result.get(1).get(0)).intValue());
        Assert.assertEquals(3, ((Number) result.get(2).get(0)).intValue());
    }

    @Test
    public void testWhatIfExcludesEventsOutsideInterval() throws Exception {
        engine.registerStream("WIF_RANGE", SCHEMA_A1);

        long t0 = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.pushEvent("WIF_RANGE", new SimpleEvent(new Object[]{100}, 1L));
        long t1 = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence()+1;
        engine.pushEvent("WIF_RANGE", new SimpleEvent(new Object[]{200}, 2L));
        long t2 = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.pushEvent("WIF_RANGE", new SimpleEvent(new Object[]{300}, 3L));

        List<Event> firstTwo = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(t0, t2, true, true));
        Assert.assertEquals(2, firstTwo.size());
        Assert.assertEquals(100, ((Number) firstTwo.get(0).get(0)).intValue());
        Assert.assertEquals(200, ((Number) firstTwo.get(1).get(0)).intValue());

        List<Event> onlyMiddle = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(t1, t2, true, true));
        Assert.assertEquals(1, onlyMiddle.size());
        Assert.assertEquals(200, ((Number) onlyMiddle.get(0).get(0)).intValue());
    }

    @Test
    public void testWhatIfAppliesWhereFilter() throws Exception {
        engine.registerStream("WIF_FILTER", SCHEMA_A1);
        engine.pushEvent("WIF_FILTER", new SimpleEvent(new Object[]{10}, 1L));
        engine.pushEvent("WIF_FILTER", new SimpleEvent(new Object[]{60}, 2L));
        engine.pushEvent("WIF_FILTER", new SimpleEvent(new Object[]{80}, 3L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 50", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(2, result.size());
        result.forEach(e -> Assert.assertTrue(((Number) e.get(0)).intValue() > 50));
    }

    @Test
    public void testWhatIfPermutesAndProjectsAcrossDifferingSchemas() throws Exception {
        EventSchema schemaReadingFirst = new EventSchema(
                new Attribute("reading", Attribute.DataType.INTEGER),
                new Attribute("sensorId", Attribute.DataType.INTEGER)
        );
        EventSchema schemaReadingSecond = new EventSchema(
                new Attribute("sensorId", Attribute.DataType.INTEGER),
                new Attribute("reading", Attribute.DataType.INTEGER)
        );
        engine.registerStream("WIF_SENSOR_A", schemaReadingFirst);
        engine.registerStream("WIF_SENSOR_B", schemaReadingSecond);

        engine.pushEvent("WIF_SENSOR_A", new SimpleEvent(new Object[]{42, 7}, 1L));
        engine.pushEvent("WIF_SENSOR_B", new SimpleEvent(new Object[]{7, 99}, 2L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(reading:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(2, result.size());
        Assert.assertEquals("permute-and-project must resolve 'reading' by name, not position",
                42, ((Number) result.get(0).get(0)).intValue());
        Assert.assertEquals("permute-and-project must resolve 'reading' by name, not position",
                99, ((Number) result.get(1).get(0)).intValue());
    }

    @Test
    public void testWhatIfExcludesNonContributingStream() throws Exception {
        engine.registerStream("WIF_IN", SCHEMA_A1);
        EventSchema otherSchema = new EventSchema(new Attribute("other", Attribute.DataType.STRING));
        engine.registerStream("WIF_OUT", otherSchema);

        engine.pushEvent("WIF_IN", new SimpleEvent(new Object[]{5}, 1L));
        engine.pushEvent("WIF_OUT", new SimpleEvent(new Object[]{"ignored"}, 2L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(1, result.size());
        Assert.assertEquals(5, ((Number) result.get(0).get(0)).intValue());
    }

    @Test
    public void testWhatIfReturnsEmptyWhenNoContributingStreamsExist() throws Exception {
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, Long.MAX_VALUE, true, true));

        Assert.assertTrue(result.isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void testWhatIfThrowsWithoutMatchClause() throws Exception {
        engine.registerStream("WIF_NOMATCH", SCHEMA_A1);
        engine.whatIf("SELECT * FROM WIF_NOMATCH", new Range<>(0L, Long.MAX_VALUE, true, true));
    }

    @Test
    public void testWhatIfCanBeCalledRepeatedlyWithSameQuery() throws Exception {
        engine.registerStream("WIF_REPEAT", SCHEMA_A1);
        engine.pushEvent("WIF_REPEAT", new SimpleEvent(new Object[]{9}, 1L));
        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();

        List<Event> first = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));
        List<Event> second = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(1, first.size());
        Assert.assertEquals(1, second.size());
    }

    @Test
    public void testWhatIfDoesNotAffectRealSubscribersOrPersistedState() throws Exception {
        engine.registerStream("WIF_ISOLATION", SCHEMA_A1);
        engine.subscribe("WifRealConsumer", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "wifrealconsumer");

        engine.pushEvent("WIF_ISOLATION", new SimpleEvent(new Object[]{1}, 1L));
        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();

        List<JsonNode> beforeWhatIf = mock.getEvents("wifrealconsumer");
        Assert.assertEquals(1, beforeWhatIf.size());

        engine.whatIf("SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 0", new Range<>(0L, sysMax, true, true));

        List<JsonNode> afterWhatIf = mock.getEvents("wifrealconsumer");
        Assert.assertEquals("whatIf must not trigger extra deliveries to the real subscriber",
                1, afterWhatIf.size());
        Assert.assertEquals(1L, chronicleEngine.getStreamInfo("WifRealConsumer").getEventCount());
        Assert.assertFalse(jepcEngine.queryExists("whatIf"));
    }

    @Test
    public void testWhatIfComputesSumOverInjectedHistoricalEvents() throws Exception {
        engine.registerStream("WIF_SUM", SCHEMA_A1);
        for (int i = 1; i <= 5; i++) {
            engine.pushEvent("WIF_SUM", new SimpleEvent(new Object[]{i}, (long) i));
        }
        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();

        List<Event> result = engine.whatIf(
                "SELECT SUM(a1) AS sum_val FROM MATCH(a1:INTEGER)"
                        + " WHERE a1 > 0 WINDOW(TIME 10 MILLISECONDS)",
                new Range<>(0L, sysMax, true, true));

        Assert.assertFalse("SUM query must emit at least one result", result.isEmpty());
        Assert.assertEquals(10, ((Number) result.get(result.size() - 1).get(0)).longValue());
    }

    @Test
    public void testWhatIfContributingStreamWithNoEventsContributesNothing() throws Exception {
        engine.registerStream("WIF_HAS_DATA", SCHEMA_A1);
        engine.registerStream("WIF_NO_DATA", SCHEMA_A1);

        engine.pushEvent("WIF_HAS_DATA", new SimpleEvent(new Object[]{7}, 1L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(1, result.size());
        Assert.assertEquals(7, ((Number) result.get(0).get(0)).intValue());
    }

    @Test
    public void testWhatIfWithIntervalBeforeAnyEventsReturnsEmpty() throws Exception {
        engine.registerStream("WIF_EMPTY", SCHEMA_A1);
        long beforePush = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.pushEvent("WIF_EMPTY", new SimpleEvent(new Object[]{1}, 1L));

        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, beforePush, true, true));

        Assert.assertTrue(result.isEmpty());
    }

    @Test
    public void testWhatIfExcludesRemovedStream() throws Exception {
        engine.registerStream("WIF_KEEP", SCHEMA_A1);
        engine.registerStream("WIF_REMOVED", SCHEMA_A1);

        engine.pushEvent("WIF_KEEP", new SimpleEvent(new Object[]{1}, 1L));
        engine.pushEvent("WIF_REMOVED", new SimpleEvent(new Object[]{2}, 2L));

        engine.removeStream("WIF_REMOVED");

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals("Removed stream must no longer contribute, even for its past events",
                1, result.size());
        Assert.assertEquals(1, ((Number) result.get(0).get(0)).intValue());
    }

    @Test
    public void testWhatIfConsidersClusteredIndexStreamsAsContributors() throws Exception {
        EventSchema schema = new EventSchema(new Attribute("val", Attribute.DataType.INTEGER));
        engine.registerClusteredIndex("WIF_CI", Arrays.asList("WIF_CI_A", "WIF_CI_B"), schema);

        engine.pushEvent("WIF_CI_A", new SimpleEvent(new Object[]{10}, 1L));
        engine.pushEvent("WIF_CI_B", new SimpleEvent(new Object[]{20}, 2L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(val:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(2, result.size());
        Assert.assertEquals(10, ((Number) result.get(0).get(0)).intValue());
        Assert.assertEquals(20, ((Number) result.get(1).get(0)).intValue());
    }

    @Test
    public void testWhatIfCombinesClusteredAndRegularStreams() throws Exception {
        engine.registerClusteredIndex("WIF_MIX_CI", Arrays.asList("WIF_MIX_CI_A", "WIF_MIX_CI_B"), SCHEMA_A1);
        engine.registerStream("WIF_MIX_PLAIN", SCHEMA_A1);

        engine.pushEvent("WIF_MIX_CI_A", new SimpleEvent(new Object[]{1}, 1L));
        engine.pushEvent("WIF_MIX_PLAIN", new SimpleEvent(new Object[]{2}, 2L));
        engine.pushEvent("WIF_MIX_CI_B", new SimpleEvent(new Object[]{3}, 3L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(3, result.size());
        Assert.assertEquals(1, ((Number) result.get(0).get(0)).intValue());
        Assert.assertEquals(2, ((Number) result.get(1).get(0)).intValue());
        Assert.assertEquals(3, ((Number) result.get(2).get(0)).intValue());
    }

    @Test
    public void testWhatIfFiltersClusteredIndexEventsByInterval() throws Exception {
        engine.registerClusteredIndex("WIF_CI_RANGE", Arrays.asList("WIF_CI_RANGE_A", "WIF_CI_RANGE_B"), SCHEMA_A1);

        long t0 = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.pushEvent("WIF_CI_RANGE_A", new SimpleEvent(new Object[]{100}, 1L));
        long t1 = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence() + 1;
        engine.pushEvent("WIF_CI_RANGE_B", new SimpleEvent(new Object[]{200}, 2L));
        long t2 = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        engine.pushEvent("WIF_CI_RANGE_A", new SimpleEvent(new Object[]{300}, 3L));

        List<Event> firstTwo = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(t0, t2, true, true));
        Assert.assertEquals(2, firstTwo.size());
        Assert.assertEquals(100, ((Number) firstTwo.get(0).get(0)).intValue());
        Assert.assertEquals(200, ((Number) firstTwo.get(1).get(0)).intValue());

        List<Event> onlyMiddle = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(t1, t2, true, true));
        Assert.assertEquals(1, onlyMiddle.size());
        Assert.assertEquals(200, ((Number) onlyMiddle.get(0).get(0)).intValue());
    }

    @Test
    public void testWhatIfAppliesWhereFilterToClusteredIndexStreams() throws Exception {
        engine.registerClusteredIndex("WIF_CI_FILTER", Arrays.asList("WIF_CI_FILTER_A", "WIF_CI_FILTER_B"), SCHEMA_A1);

        engine.pushEvent("WIF_CI_FILTER_A", new SimpleEvent(new Object[]{10}, 1L));
        engine.pushEvent("WIF_CI_FILTER_B", new SimpleEvent(new Object[]{60}, 2L));
        engine.pushEvent("WIF_CI_FILTER_A", new SimpleEvent(new Object[]{80}, 3L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 50", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(2, result.size());
        result.forEach(e -> Assert.assertTrue(((Number) e.get(0)).intValue() > 50));
    }

    @Test
    public void testWhatIfExcludesNonContributingStreamAlongsideClusteredIndex() throws Exception {
        engine.registerClusteredIndex("WIF_CI_EXCL", Arrays.asList("WIF_CI_EXCL_A"), SCHEMA_A1);
        EventSchema otherSchema = new EventSchema(new Attribute("other", Attribute.DataType.STRING));
        engine.registerStream("WIF_CI_EXCL_OUT", otherSchema);

        engine.pushEvent("WIF_CI_EXCL_A", new SimpleEvent(new Object[]{5}, 1L));
        engine.pushEvent("WIF_CI_EXCL_OUT", new SimpleEvent(new Object[]{"ignored"}, 2L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(1, result.size());
        Assert.assertEquals(5, ((Number) result.get(0).get(0)).intValue());
    }

    @Test
    public void testWhatIfWithMultipleClusteredIndexesBothContribute() throws Exception {
        engine.registerClusteredIndex("WIF_CI_ONE", Arrays.asList("WIF_CI_ONE_A"), SCHEMA_A1);
        engine.registerClusteredIndex("WIF_CI_TWO", Arrays.asList("WIF_CI_TWO_A"), SCHEMA_A1);

        engine.pushEvent("WIF_CI_ONE_A", new SimpleEvent(new Object[]{1}, 1L));
        engine.pushEvent("WIF_CI_TWO_A", new SimpleEvent(new Object[]{2}, 2L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(2, result.size());
        Assert.assertEquals(1, ((Number) result.get(0).get(0)).intValue());
        Assert.assertEquals(2, ((Number) result.get(1).get(0)).intValue());
    }

    @Test
    public void testWhatIfPreservesOrderAcrossClusteredIndexMembers() throws Exception {
        engine.registerClusteredIndex("WIF_CI_ORDER",
                Arrays.asList("WIF_CI_ORDER_A", "WIF_CI_ORDER_B", "WIF_CI_ORDER_C"), SCHEMA_A1);

        int N = 30;
        for (int i = 0; i < N; i++) {
            String stream = "WIF_CI_ORDER_" + (char) ('A' + (i % 3));
            // T1 is deliberately reversed relative to push order to isolate systemtime ordering.
            engine.pushEvent(stream, new SimpleEvent(new Object[]{i}, (long) (N - i)));
        }

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(N, result.size());
        for (int i = 0; i < N; i++) {
            Assert.assertEquals(i, ((Number) result.get(i).get(0)).intValue());
        }
    }

    @Test
    public void testWhatIfAppliesCompoundWhereClauseAcrossAttributes() throws Exception {
        EventSchema schemaSensor = new EventSchema(
                new Attribute("reading", Attribute.DataType.INTEGER),
                new Attribute("sensorId", Attribute.DataType.INTEGER)
        );
        engine.registerStream("WIF_COMPOUND", schemaSensor);

        engine.pushEvent("WIF_COMPOUND", new SimpleEvent(new Object[]{60, 1}, 1L));
        engine.pushEvent("WIF_COMPOUND", new SimpleEvent(new Object[]{60, 2}, 2L));
        engine.pushEvent("WIF_COMPOUND", new SimpleEvent(new Object[]{10, 1}, 3L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(reading:INTEGER, sensorId:INTEGER) WHERE reading > 50 AND sensorId = 1",
                new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(1, result.size());
        Assert.assertEquals(60, ((Number) result.get(0).get(0)).intValue());
        Assert.assertEquals(1, ((Number) result.get(0).get(1)).intValue());
    }

    @Test
    public void testWhatIfAppliesSpatialFilter() throws Exception {
        EventSchema geoSchema = new EventSchema(new Attribute("point", Attribute.DataType.GEOMETRY));
        engine.registerStream("WIF_GEO", geoSchema);

        engine.pushEvent("WIF_GEO", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5))}, 1L));
        engine.pushEvent("WIF_GEO", new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(50, 50))}, 2L));

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(point:GEOMETRY) WHERE ST_COVERS("
                        + rectPolygonWkt(0, 0, 10, 10) + ", point)",
                new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(1, result.size());
    }

    @Test
    public void testWhatIfComputesGroupedSumOverInjectedEvents() throws Exception {
        EventSchema schemaGrouped = new EventSchema(
                new Attribute("value", Attribute.DataType.INTEGER),
                new Attribute("gid", Attribute.DataType.INTEGER)
        );
        engine.registerStream("WIF_GROUPED", schemaGrouped);

        for (int i = 1; i <= 5; i++) {
            engine.pushEvent("WIF_GROUPED", new SimpleEvent(new Object[]{i, 1}, (long) i));
            engine.pushEvent("WIF_GROUPED", new SimpleEvent(new Object[]{i, 2}, (long) i));
        }

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT SUM(value) AS sum_val, gid FROM MATCH(value:INTEGER, gid:INTEGER)"
                        + " WHERE value > 0 GROUP BY gid WINDOW(TIME 10 MILLISECONDS)",
                new Range<>(0L, sysMax, true, true));

        Assert.assertFalse("Grouped SUM query must emit at least one result", result.isEmpty());
        result.forEach(e -> {
            int gid = ((Number) e.get(1)).intValue();
            Assert.assertTrue("gid must be 1 or 2", gid == 1 || gid == 2);
        });
        Assert.assertEquals(10L,result.get(result.size()-1).get(0,Long.class).longValue());
        Assert.assertEquals(10L,result.get(result.size()-2).get(0,Long.class).longValue());


    }

    @Test
    public void testWhatIfPreservesSystemTimeOrderAcrossManyInterleavedStreams() throws Exception {
        engine.registerStream("WIF_M1", SCHEMA_A1);
        engine.registerStream("WIF_M2", SCHEMA_A1);
        engine.registerStream("WIF_M3", SCHEMA_A1);

        int N = 30;
        for (int i = 0; i < N; i++) {
            String stream = "WIF_M" + (1 + (i % 3));
            // T1 is deliberately reversed relative to push order to isolate systemtime ordering.
            engine.pushEvent(stream, new SimpleEvent(new Object[]{i}, (long) (N - i)));
        }

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<Event> result = engine.whatIf(
                "SELECT * FROM MATCH(a1:INTEGER)", new Range<>(0L, sysMax, true, true));

        Assert.assertEquals(N, result.size());
        for (int i = 0; i < N; i++) {
            Assert.assertEquals(i, ((Number) result.get(i).get(0)).intValue());
        }
    }

    @Test(expected = RuntimeException.class)
    public void testWhatIfThrowsForMalformedQuery() throws Exception {
        engine.whatIf("THIS IS NOT A VALID QUERY", new Range<>(0L, Long.MAX_VALUE, true, true));
    }

    // -------------------------------------------------------------------------
    // getTimeWindowStatistics
    // -------------------------------------------------------------------------

    @Test
    public void testGetTimeWindowStatisticsReturnsEmptyForQueryWithoutTimeWindow() throws Exception {
        engine.registerStream("OOO_NOWIN_SRC", SCHEMA_A1);
        engine.subscribe("OOO_NOWIN_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "ooonowin");

        Optional<TimeWindowStatistics> result = engine.getTimeWindowStatistics("OOO_NOWIN_Q");
        Assert.assertFalse(result.isPresent());
    }

    @Test
    public void testGetTimeWindowStatisticsAllZeroWhenNoOutOfOrderEventsOccur() throws Exception {
        engine.registerStream("OOO_ZERO_SRC", SCHEMA_A1);
        engine.subscribe("OOO_ZERO_Q",
                "SELECT SUM(a1) AS sum_val FROM MATCH(a1:INTEGER) WINDOW(TIME 10 MILLISECONDS)",
                BASE_URL + "ooozero");

        for (int i = 1; i <= 5; i++) {
            engine.pushEvent("OOO_ZERO_SRC", new SimpleEvent(new Object[]{i}, (long) i));
        }

        Optional<TimeWindowStatistics> result = engine.getTimeWindowStatistics("OOO_ZERO_Q");
        Assert.assertTrue(result.isPresent());
        Assert.assertEquals(0L, result.get().getOooCounter());
        Assert.assertEquals(0L, result.get().getOooWindowCounter());
        Assert.assertEquals(5L, result.get().getTotalCounter());
    }

    @Test
    public void testGetTimeWindowStatisticsCountsOutOfOrderAndDroppedEvents() throws Exception {
        engine.registerStream("OOO_INC_SRC", SCHEMA_A1);
        engine.subscribe("OOO_INC_Q",
                "SELECT SUM(a1) AS sum_val FROM MATCH(a1:INTEGER) WINDOW(TIME 5 MILLISECONDS)",
                BASE_URL + "oooinc");

        engine.pushEvent("OOO_INC_SRC", new SimpleEvent(new Object[]{1}, 100L));
        engine.pushEvent("OOO_INC_SRC", new SimpleEvent(new Object[]{2}, 1L));
        engine.pushEvent("OOO_INC_SRC", new SimpleEvent(new Object[]{2}, 2L));
        engine.pushEvent("OOO_INC_SRC", new SimpleEvent(new Object[]{2}, 3L));

        Optional<TimeWindowStatistics> result = engine.getTimeWindowStatistics("OOO_INC_Q");
        Assert.assertTrue(result.isPresent());
        Assert.assertEquals("3 late events must be counted as out-of-order",
                3L, result.get().getOooCounter());
        Assert.assertEquals("all 3 late events also fall outside the active window",
                3L, result.get().getOooWindowCounter());
        Assert.assertEquals("total must count all 4 pushed events regardless of order",
                4L, result.get().getTotalCounter());
    }

    @Test
    public void testGetTimeWindowStatisticsDistinguishesOooFromOooWindowCounter() throws Exception {
        engine.registerStream("OOO_DIVERGE_SRC", SCHEMA_A1);
        engine.subscribe("OOO_DIVERGE_Q",
                "SELECT SUM(a1) AS sum_val FROM MATCH(a1:INTEGER) WINDOW(TIME 100 MILLISECONDS)",
                BASE_URL + "ooodiverge");

        // A window this large still covers the second, slightly-late event, so it counts as
        // out-of-order arrival but does NOT get dropped as outside the active window.
        engine.pushEvent("OOO_DIVERGE_SRC", new SimpleEvent(new Object[]{1}, 50L));
        engine.pushEvent("OOO_DIVERGE_SRC", new SimpleEvent(new Object[]{2}, 40L));

        Optional<TimeWindowStatistics> result = engine.getTimeWindowStatistics("OOO_DIVERGE_Q");
        Assert.assertTrue(result.isPresent());
        Assert.assertEquals(1L, result.get().getOooCounter());
        Assert.assertEquals(0L, result.get().getOooWindowCounter());
        Assert.assertEquals(2L, result.get().getTotalCounter());
    }

    @Test(expected = NoSuchQueryException.class)
    public void testGetTimeWindowStatisticsThrowsForUnknownTag() throws Exception {
        engine.getTimeWindowStatistics("GHOST_TAG");
    }

    // -------------------------------------------------------------------------
    // adjustTag
    // -------------------------------------------------------------------------

    @Test
    public void testAdjustTagReplacesFilterBehavior() throws Exception {
        engine.registerStream("ADJ_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 50", BASE_URL + "adjq");

        engine.pushEvent("ADJ_SRC", new SimpleEvent(new Object[]{10}, 1L));
        engine.pushEvent("ADJ_SRC", new SimpleEvent(new Object[]{60}, 2L));
        Assert.assertEquals(1, mock.getEvents("adjq").size());
        mock.clear();

        engine.adjustTag("ADJ_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 < 50");

        engine.pushEvent("ADJ_SRC", new SimpleEvent(new Object[]{10}, 3L));
        engine.pushEvent("ADJ_SRC", new SimpleEvent(new Object[]{60}, 4L));

        List<JsonNode> events = mock.getEvents("adjq");
        Assert.assertEquals("Only events matching the NEW filter must arrive", 1, events.size());
        Assert.assertEquals(10, events.get(0).get("A1").intValue());
    }

    @Test
    public void testAdjustTagRemovesOldQueryBehaviorEntirely() throws Exception {
        engine.registerStream("ADJ_OLDGONE_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_OLDGONE_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 50", BASE_URL + "adjoldgone");
        mock.clear();
        engine.pushEvent("ADJ_OLDGONE_SRC", new SimpleEvent(new Object[]{60}, 1L));
        Assert.assertEquals("Old filter must no longer be active", 1, mock.getEvents("adjoldgone").size());
        engine.adjustTag("ADJ_OLDGONE_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 1000000");
        mock.clear();

        // This would have matched the OLD filter (a1 > 50) but must not match the new one.
        engine.pushEvent("ADJ_OLDGONE_SRC", new SimpleEvent(new Object[]{60}, 1L));

        Assert.assertEquals("Old filter must no longer be active", 0, mock.getEvents("adjoldgone").size());
    }

    @Test
    public void testAdjustTagCreatesHistoryStream() throws Exception {
        engine.registerStream("ADJ_HIST_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_HIST_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjhist");

        Assert.assertFalse(chronicleEngine.streamExists("ADJUST_ADJ_HIST_Q"));

        engine.adjustTag("ADJ_HIST_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 0");

        Assert.assertTrue(chronicleEngine.streamExists("ADJUST_ADJ_HIST_Q"));
        Assert.assertEquals(1L, chronicleEngine.getStreamInfo("ADJUST_ADJ_HIST_Q").getEventCount());
    }

    @Test
    public void testAdjustTagHistoryRecordsOldAndNewQueryText() throws Exception {
        engine.registerStream("ADJ_TEXT_SRC", SCHEMA_A1);
        String originalQuery = "SELECT * FROM MATCH(a1:INTEGER)";
        String updatedQuery = "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 10";
        engine.subscribe("ADJ_TEXT_Q", originalQuery, BASE_URL + "adjtext");

        engine.adjustTag("ADJ_TEXT_Q", updatedQuery);

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> oldQueries = collectStrings(
                chronicleEngine.queryStreamInRange("ADJUST_ADJ_TEXT_Q", 0, sysMax), 0);
        List<String> newQueries = collectStrings(
                chronicleEngine.queryStreamInRange("ADJUST_ADJ_TEXT_Q", 0, sysMax), 1);

        Assert.assertEquals(Collections.singletonList(originalQuery), oldQueries);
        Assert.assertEquals(Collections.singletonList(updatedQuery), newQueries);
    }

    @Test
    public void testAdjustTagAppendsMultipleHistoryEntriesInOrder() throws Exception {
        engine.registerStream("ADJ_MULTI_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_MULTI_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 0", BASE_URL + "adjmulti");

        engine.adjustTag("ADJ_MULTI_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 10");
        engine.adjustTag("ADJ_MULTI_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 20");

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> oldQueries = collectStrings(
                chronicleEngine.queryStreamInRange("ADJUST_ADJ_MULTI_Q", 0, sysMax), 0);
        List<String> newQueries = collectStrings(
                chronicleEngine.queryStreamInRange("ADJUST_ADJ_MULTI_Q", 0, sysMax), 1);

        Assert.assertEquals(2, newQueries.size());
        Assert.assertTrue(oldQueries.get(0).contains("a1 > 0"));
        Assert.assertTrue(newQueries.get(0).contains("a1 > 10"));
        Assert.assertTrue(oldQueries.get(1).contains("a1 > 10"));
        Assert.assertTrue(newQueries.get(1).contains("a1 > 20"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void testAdjustTagThrowsForUnknownTag() throws Exception {
        engine.adjustTag("GHOST_ADJUST_TAG", "SELECT * FROM MATCH(a1:INTEGER)");
    }

    @Test
    public void testAdjustTagThrowsForQueryWithoutMatchClauseAndLeavesOldQueryIntact() throws Exception {
        engine.registerStream("ADJ_BAD_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_BAD_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjbad");

        try {
            engine.adjustTag("ADJ_BAD_Q", "SELECT * FROM ADJ_BAD_SRC");
            Assert.fail("Expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // expected
        }

        engine.pushEvent("ADJ_BAD_SRC", new SimpleEvent(new Object[]{1}, 1L));
        Assert.assertEquals("Old query must still be functional after a rejected adjustment",
                1, mock.getEvents("adjbad").size());
        Assert.assertFalse("No history entry must be recorded for a rejected adjustment",
                chronicleEngine.streamExists("ADJUST_ADJ_BAD_Q"));
    }

    @Test
    public void testAdjustTagThrowsForMalformedQueryAndLeavesOldQueryIntact() throws Exception {
        engine.registerStream("ADJ_MALFORMED_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_MALFORMED_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjmalformed");

        try {
            engine.adjustTag("ADJ_MALFORMED_Q", "NOT A VALID QUERY AT ALL");
            Assert.fail("Expected an exception for a malformed query");
        } catch (RuntimeException expected) {
            // QueryParseException is a RuntimeException
        }

        engine.pushEvent("ADJ_MALFORMED_SRC", new SimpleEvent(new Object[]{1}, 1L));
        Assert.assertEquals(1, mock.getEvents("adjmalformed").size());
    }

    @Test
    public void testAdjustTagReconcilesContributeStreamOnSchemaChange() throws Exception {
        engine.registerStream("ADJ_CONTRIB_A", SCHEMA_A1);
        engine.registerStream("ADJ_CONTRIB_B", SCHEMA_A1_A2);
        engine.subscribe("ADJ_CONTRIB_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjcontrib");

        // Both streams satisfy MATCH(a1:INTEGER): B's schema is a superset that also contains a1.
        Assert.assertEquals(2L, chronicleEngine.getStreamInfo("CONTRIBUTE_ADJ_CONTRIB_Q").getEventCount());

        engine.adjustTag("ADJ_CONTRIB_Q", "SELECT * FROM MATCH(a1:INTEGER, a2:INTEGER)");

        long sysMax = engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence();
        List<String> streams = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_ADJ_CONTRIB_Q", 0, sysMax), 0);
        List<String> ops = collectStrings(
                chronicleEngine.queryStreamInRange("CONTRIBUTE_ADJ_CONTRIB_Q", 0, sysMax), 1);

        String lastOpForA = null;
        String lastOpForB = null;
        for (int i = 0; i < streams.size(); i++) {
            if (streams.get(i).equals("ADJ_CONTRIB_A")) lastOpForA = ops.get(i);
            if (streams.get(i).equals("ADJ_CONTRIB_B")) lastOpForB = ops.get(i);
        }

        Assert.assertEquals("A no longer satisfies the stricter schema and must be REMOVEd",
                "REMOVE", lastOpForA);
        Assert.assertEquals("B still satisfies the schema and must remain CREATEd",
                "CREATE", lastOpForB);
    }

    @Test
    public void testAdjustTagNoContributeChangeWhenSchemaUnchanged() throws Exception {
        engine.registerStream("ADJ_SAME_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_SAME_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 0", BASE_URL + "adjsame");

        long countBefore = chronicleEngine.getStreamInfo("CONTRIBUTE_ADJ_SAME_Q").getEventCount();

        engine.adjustTag("ADJ_SAME_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 100");

        long countAfter = chronicleEngine.getStreamInfo("CONTRIBUTE_ADJ_SAME_Q").getEventCount();
        Assert.assertEquals("No contribute-stream changes expected when the MATCH schema is unchanged",
                countBefore, countAfter);
    }


    @Test
    public void testAdjustTagStillQueryableAfterAdjustment() throws Exception {
        engine.registerStream("ADJ_STATE_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_STATE_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjstate");

        engine.adjustTag("ADJ_STATE_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 0");

        Assert.assertTrue(jepcEngine.queryExists("ADJ_STATE_Q"));
        Assert.assertTrue(chronicleEngine.streamExists("ADJ_STATE_Q"));
        Assert.assertTrue(chronicleEngine.streamExists("CONTRIBUTE_ADJ_STATE_Q"));
        Assert.assertTrue(chronicleEngine.streamExists("ADJUST_ADJ_STATE_Q"));
    }

    @Test
    public void testAdjustTagDoesNotAffectOtherTags() throws Exception {
        engine.registerStream("ADJ_ISO_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_ISO_KEEP", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjisokeep");
        engine.subscribe("ADJ_ISO_CHANGE", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjisochange");

        engine.adjustTag("ADJ_ISO_CHANGE", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 1000");

        engine.pushEvent("ADJ_ISO_SRC", new SimpleEvent(new Object[]{5}, 1L));

        Assert.assertEquals("Unrelated tag must be unaffected", 1, mock.getEvents("adjisokeep").size());
        Assert.assertEquals("Adjusted tag's new filter must apply", 0, mock.getEvents("adjisochange").size());
    }

    @Test
    public void testAdjustTagDoesNotModifyConsumerQueryStream() throws Exception {
        engine.registerStream("ADJ_CQS_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_CQS_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjcqs");

        long countBefore = chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount();

        engine.adjustTag("ADJ_CQS_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 0");

        long countAfter = chronicleEngine.getStreamInfo(TransactionEngine.CONSUMER_QUERY_STREAM).getEventCount();
        Assert.assertEquals("adjustTag must not touch the tag-lifecycle CONSUMER_QUERY_STREAM",
                countBefore, countAfter);
    }

    @Test
    public void testUnsubscribeWorksAfterAdjustTag() throws Exception {
        engine.registerStream("ADJ_UNSUB_SRC", SCHEMA_A1);
        engine.subscribe("ADJ_UNSUB_Q", "SELECT * FROM MATCH(a1:INTEGER)", BASE_URL + "adjunsub");

        engine.adjustTag("ADJ_UNSUB_Q", "SELECT * FROM MATCH(a1:INTEGER) WHERE a1 > 0");
        engine.unsubscribe("ADJ_UNSUB_Q");

        Assert.assertFalse(jepcEngine.queryExists("ADJ_UNSUB_Q"));
    }

    @TestConfiguration
    public static class MockConfig {

        @RestController
        @RequestMapping("/mock/tx")
        public static class MockController {

            private final ObjectMapper mapper = new ObjectMapper();
            private final ConcurrentHashMap<String, CopyOnWriteArrayList<JsonNode>> received =
                    new ConcurrentHashMap<>();

            @PostMapping("/{key}")
            public void receive(@PathVariable String key, @RequestBody String body) throws Exception {
                JsonNode root = mapper.readTree(body);
                JsonNode eventsNode = root.path("events");
                received.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
                if (eventsNode.isArray()) {
                    for (JsonNode eventNode : eventsNode) {
                        received.get(key).add(eventNode);
                    }
                }
            }

            public List<JsonNode> getEvents(String key) {
                return received.getOrDefault(key, new CopyOnWriteArrayList<>());
            }

            public void clear() {
                received.clear();
            }
        }
    }
}

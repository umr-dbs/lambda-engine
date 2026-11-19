package de.umr.lambda.rest.engine;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.jepc.v2.api.provider.EventSink;
import org.junit.*;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Ignore
public class QueueBasedTransactionalEngineThroughputTest {

    private static final Path ROOT_DIR = Paths.get("./benchDirQueue");
    private static final Path CHRONICLE_DIR = ROOT_DIR.resolve("chronicle");
    private static final Path JEPC_DIR = ROOT_DIR.resolve("jepc");
    private static final Path TRANSACTION_DIR = ROOT_DIR.resolve("transaction");

    private static final String UNUSED_URL = "http://localhost:1/unused/";

    private static final int EVENTS_PER_STREAM = Integer.getInteger("bench.eventsPerStream", 20_000);
    private static final int PRODUCER_THREADS = Integer.getInteger("bench.producers", 4);
    private static final int VALUE_RANGE = Integer.getInteger("bench.valueRange", 1000);
    private static final int LARGE_STREAMS = Integer.getInteger("bench.streams", 200);
    private static final int LARGE_SUBSCRIPTIONS = Integer.getInteger("bench.subscriptions", 200);
    private static final int LARGE_EVENTS_PER_STREAM = Integer.getInteger("bench.largeEvents", 500);

    private static final int SELECTIVITY_PERCENT = Integer.getInteger("bench.selectivity", 100);

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;

    private final AtomicLong resultsSeen = new AtomicLong();



    private static final EventSchema SCHEMA_SENSOR = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER),
            new Attribute("sensorId", Attribute.DataType.INTEGER),
            new Attribute("quality", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_TRADE = new EventSchema(
            new Attribute("price", Attribute.DataType.INTEGER),
            new Attribute("qty", Attribute.DataType.INTEGER),
            new Attribute("traderId", Attribute.DataType.INTEGER),
            new Attribute("marketId", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_WEATHER = new EventSchema(
            new Attribute("temp", Attribute.DataType.INTEGER),
            new Attribute("humidity", Attribute.DataType.INTEGER),
            new Attribute("pressure", Attribute.DataType.INTEGER),
            new Attribute("windSpeed", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_VEHICLE = new EventSchema(
            new Attribute("speed", Attribute.DataType.INTEGER),
            new Attribute("distance", Attribute.DataType.INTEGER),
            new Attribute("fuelLevel", Attribute.DataType.INTEGER),
            new Attribute("rpm", Attribute.DataType.INTEGER),
            new Attribute("gear", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_NETWORK = new EventSchema(
            new Attribute("latency", Attribute.DataType.INTEGER),
            new Attribute("bandwidth", Attribute.DataType.INTEGER),
            new Attribute("packetLoss", Attribute.DataType.INTEGER),
            new Attribute("nodeId", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_POWER = new EventSchema(
            new Attribute("voltage", Attribute.DataType.INTEGER),
            new Attribute("amperage", Attribute.DataType.INTEGER),
            new Attribute("watt", Attribute.DataType.INTEGER),
            new Attribute("frequency", Attribute.DataType.INTEGER),
            new Attribute("phase", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_HEALTH = new EventSchema(
            new Attribute("heartRate", Attribute.DataType.INTEGER),
            new Attribute("systolic", Attribute.DataType.INTEGER),
            new Attribute("oxygen", Attribute.DataType.INTEGER),
            new Attribute("bodyTemp", Attribute.DataType.INTEGER),
            new Attribute("steps", Attribute.DataType.INTEGER),
            new Attribute("calories", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_FACTORY = new EventSchema(
            new Attribute("machineTemp", Attribute.DataType.INTEGER),
            new Attribute("vibration", Attribute.DataType.INTEGER),
            new Attribute("output", Attribute.DataType.INTEGER),
            new Attribute("waste", Attribute.DataType.INTEGER),
            new Attribute("shift", Attribute.DataType.INTEGER));

    private static final EventSchema SCHEMA_CARD = new EventSchema(
            new Attribute("cardId", Attribute.DataType.INTEGER),
            new Attribute("txnType", Attribute.DataType.INTEGER),
            new Attribute("amount", Attribute.DataType.LONG));

    private static final EventSchema SCHEMA_AUDIT = new EventSchema(
            new Attribute("actor", Attribute.DataType.STRING),
            new Attribute("code", Attribute.DataType.INTEGER),
            new Attribute("severity", Attribute.DataType.INTEGER));

    private static final EventSchema[] SCHEMAS = {
            SCHEMA_SENSOR, SCHEMA_TRADE, SCHEMA_WEATHER, SCHEMA_VEHICLE, SCHEMA_NETWORK,
            SCHEMA_POWER, SCHEMA_HEALTH, SCHEMA_FACTORY, SCHEMA_CARD, SCHEMA_AUDIT};

    private static final String[] SCHEMA_NAMES = {
            "SENSOR", "TRADE", "WEATHER", "VEHICLE", "NETWORK",
            "POWER", "HEALTH", "FACTORY", "CARD", "AUDIT"};

    @Before
    public void setup() throws IOException {
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
        resultsSeen.set(0);
    }

    @After
    public void teardown() throws Exception {
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
    }


    private static String streamName(int index) {
        return "S_" + SCHEMA_NAMES[index % SCHEMAS.length] + "_" + (index / SCHEMAS.length);
    }

    private static EventSchema schemaOf(int index) {
        return SCHEMAS[index % SCHEMAS.length];
    }

    private static Event eventFor(int schemaIndex, int rawIndex) {
        int i = VALUE_RANGE == Integer.MAX_VALUE ? rawIndex : (rawIndex % VALUE_RANGE) + 1;
        int comp = VALUE_RANGE == Integer.MAX_VALUE ? Integer.MAX_VALUE - i : VALUE_RANGE - i;
        switch (schemaIndex) {
            case 0:
                return new SimpleEvent(new Object[]{i, i % 5, i % 4}, rawIndex);
            case 1:
                return new SimpleEvent(new Object[]{i, comp, i % 4, i % 3}, rawIndex);
            case 2:
                return new SimpleEvent(new Object[]{i, comp, i, comp}, rawIndex);
            case 3:
                return new SimpleEvent(new Object[]{i, comp, i, comp, i % 6}, rawIndex);
            case 4:
                return new SimpleEvent(new Object[]{i, comp, i / 10, i % 10}, rawIndex);
            case 5:
                return new SimpleEvent(new Object[]{i, comp, i, comp, i % 3}, rawIndex);
            case 6:
                return new SimpleEvent(new Object[]{i, comp, i, comp, i, comp}, rawIndex);
            case 7:
                return new SimpleEvent(new Object[]{i, comp, i, comp, i % 3}, rawIndex);
            case 8:
                return new SimpleEvent(new Object[]{i % 50, i % 4, (long) i}, rawIndex);
            default:
                return new SimpleEvent(new Object[]{"actor-" + (i % 100), i, i % 5}, rawIndex);
        }
    }

    private static String matchClause(EventSchema schema, int attributes) {
        StringBuilder clause = new StringBuilder("MATCH(");
        for (int i = 0; i < attributes; i++) {
            if (i > 0)
                clause.append(", ");
            clause.append(schema.getAttribute(i).getName())
                    .append(":")
                    .append(schema.getAttribute(i).getType().name());
        }
        return clause.append(")").toString();
    }


    private static String queryFor(int index) {
        int schemaIndex = index % SCHEMAS.length;
        int shape = (index / SCHEMAS.length) % 5;
        int range = VALUE_RANGE == Integer.MAX_VALUE ? 1000 : VALUE_RANGE;
        int threshold;
        if (SELECTIVITY_PERCENT >= 100) {
            threshold = (index * 37) % Math.max(2, range);
        } else {
            // let through about SELECTIVITY_PERCENT of the value range, with a different cut per
            // subscription so no two predicates are identical
            int band = Math.max(1, range * SELECTIVITY_PERCENT / 100);
            threshold = range - band - (index % Math.max(1, band / 2));
            if (threshold < 1)
                threshold = 1;
        }
        EventSchema schema = SCHEMAS[schemaIndex];

        if (schemaIndex == 8) {
            String match = matchClause(schema, 3);
            switch (shape) {
                case 0:
                    return "SELECT * FROM " + match + " WHERE amount > " + threshold;
                case 1:
                    return "SELECT SUM(amount) AS total FROM " + match + " WHERE amount > " + threshold
                            + " GROUP BY cardId WINDOW(TIME 10 MILLISECONDS)";
                case 2:
                    return "SELECT AVG(amount) AS average FROM " + match + " WHERE amount > " + threshold
                            + " WINDOW(TIME 10 MILLISECONDS)";
                case 3:
                    return "SELECT cardId FROM " + match
                            + " MATCH_RECOGNIZE(MEASURES A.cardId AS cardId PATTERN A B C"
                            + " DEFINE A AS txnType = 1, B AS txnType = 2, C AS txnType = 3"
                            + " PARTITION BY cardId WITHIN 500 MILLISECONDS)";
                default:
                    return "SELECT * FROM " + match + " WHERE txnType = " + (index % 4);
            }
        }
        if (schemaIndex == 9) {
            // The grammar rejects a STRING attribute inside a MATCH clause.
            String match = "MATCH(code:INTEGER, severity:INTEGER)";
            switch (shape) {
                case 0:
                    return "SELECT * FROM " + match + " WHERE code > " + threshold;
                case 1:
                    return "SELECT SUM(code) AS total FROM " + match + " WHERE code > " + threshold
                            + " WINDOW(TIME 10 MILLISECONDS)";
                case 2:
                    return "SELECT AVG(code) AS average FROM " + match + " WHERE code > " + threshold
                            + " GROUP BY severity WINDOW(TIME 10 MILLISECONDS)";
                case 3:
                    return "SELECT * FROM " + match + " WHERE severity > " + (index % 5);
                default:
                    return "SELECT * FROM " + match + " WHERE code > " + threshold
                            + " AND code < " + (threshold + (SELECTIVITY_PERCENT >= 100 ? 400
                            : Math.max(2, range * SELECTIVITY_PERCENT / 100)));
            }
        }

        String first = schema.getAttribute(0).getName();
        String second = schema.getAttribute(1).getName();
        String last = schema.getAttribute(schema.getNumAttributes() - 1).getName();
        String two = matchClause(schema, 2);
        switch (shape) {
            case 0:
                return "SELECT * FROM " + two + " WHERE " + first + " > " + threshold;
            case 1:
                return "SELECT SUM(" + first + ") AS total FROM " + two
                        + " WHERE " + first + " > " + threshold + " WINDOW(TIME 10 MILLISECONDS)";
            case 2:
                return "SELECT AVG(" + second + ") AS average FROM " + two
                        + " WHERE " + second + " > " + threshold + " WINDOW(TIME 10 MILLISECONDS)";
            case 3:
                return "SELECT SUM(" + first + ") AS total, " + last + " FROM "
                        + matchClause(schema, schema.getNumAttributes())
                        + " WHERE " + first + " > " + threshold
                        + " GROUP BY " + last + " WINDOW(TIME 10 MILLISECONDS)";
            default:
                return "SELECT * FROM " + two + " WHERE " + first + " > " + threshold
                        + " AND " + first + " < " + (threshold + (SELECTIVITY_PERCENT >= 100 ? 400
                        : Math.max(2, range * SELECTIVITY_PERCENT / 100)));
        }
    }



    private interface Workload extends AutoCloseable {
        void registerStream(String name, EventSchema schema) throws Exception;

        void subscribe(String tag, String query) throws Exception;

        void push(String stream, Event event) throws Exception;

        void pushBatch(String stream, List<Event> events) throws Exception;

        void finish() throws Exception;

        default long eventBatches() {
            return 0;
        }

        default long resultBatches() {
            return 0;
        }
    }

    private EventSink counter() {
        return event -> resultsSeen.incrementAndGet();
    }

    private final class QueueWorkload implements Workload {

        private final QueueBasedTransactionalEngine engine;

        QueueWorkload() throws IOException, EPException {
            this.engine = new QueueBasedTransactionalEngine(
                    TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);
        }

        @Override
        public void registerStream(String name, EventSchema schema) throws Exception {
            engine.registerStream(name, schema);
        }

        @Override
        public void subscribe(String tag, String query) throws Exception {
            engine.subscribe(tag, query, UNUSED_URL + tag);
            engine.setResultDelegate(tag, counter());
        }

        @Override
        public void push(String stream, Event event) {
            engine.pushEvent(stream, event);
        }

        @Override
        public void pushBatch(String stream, List<Event> events) {
            engine.pushBatch(stream, events);
        }

        @Override
        public void finish() throws Exception {
            engine.awaitApplied();
            engine.awaitApplied();
        }

        @Override
        public long eventBatches() {
            return engine.getAppliedBatches().get();
        }

        @Override
        public long resultBatches() {
            return engine.getAppliedResultBatches().get();
        }

        @Override
        public void close() throws Exception {
            engine.close();
        }
    }

    private final class DirectWorkload implements Workload {

        private final TransactionEngine engine;

        DirectWorkload() throws IOException, EPException {
            this.engine = new TransactionEngine(
                    TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);
        }

        @Override
        public void registerStream(String name, EventSchema schema) throws Exception {
            engine.registerStream(name, schema);
        }

        @Override
        public void subscribe(String tag, String query) throws Exception {
            engine.subscribe(tag, query, UNUSED_URL + tag);
            engine.setResultDelegate(tag, counter());
        }

        @Override
        public void push(String stream, Event event) {
            engine.pushEvent(stream, event);
        }

        @Override
        public void pushBatch(String stream, List<Event> events) throws Exception {
            engine.batchInsert(Collections.nCopies(events.size(), stream), events);
        }

        @Override
        public void finish() {
        }

        @Override
        public void close() throws Exception {
            engine.close();
        }
    }

    // -------------------------------------------------------------------------
    // one run
    // -------------------------------------------------------------------------

    private static final class Measurement {
        String engine;
        int streams;
        int subscriptions;
        int producers;
        int batchSize;
        long events;
        long results;
        long setupMs;
        long handOffMs;
        long totalMs;
        long eventBatches;
        long resultBatches;

        long ingestPerSecond() {
            return events * 1000 / Math.max(1, totalMs);
        }

        long handOffPerSecond() {
            return events * 1000 / Math.max(1, handOffMs);
        }

        long recordsPerSecond() {
            return (events + results) * 1000 / Math.max(1, totalMs);
        }

        double amplification() {
            return results / (double) Math.max(1, events);
        }
    }

    private Measurement measure(String engineKind, int streams, int subscriptions,
                                int eventsPerStream, int producers, int batchSize) throws Exception {

        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
        resultsSeen.set(0);
        chronicleEngine = new ChronicleEngine(CHRONICLE_DIR);
        jepcEngine = new JEPCEngine(JEPC_DIR);

        Workload workload = "queue".equals(engineKind) ? new QueueWorkload() : new DirectWorkload();
        Measurement measurement = new Measurement();
        measurement.engine = engineKind;
        measurement.streams = streams;
        measurement.subscriptions = subscriptions;
        measurement.producers = producers;
        measurement.batchSize = batchSize;

        try {
            long setupStart = System.nanoTime();
            for (int s = 0; s < streams; s++)
                workload.registerStream(streamName(s), schemaOf(s));
            for (int q = 0; q < subscriptions; q++)
                workload.subscribe(String.format("Q%04d", q), queryFor(q));
            measurement.setupMs = (System.nanoTime() - setupStart) / 1_000_000;

            long start = System.nanoTime();
            if (batchSize > 1) {
                for (int from = 1; from <= eventsPerStream; from += batchSize) {
                    int to = Math.min(eventsPerStream, from + batchSize - 1);
                    for (int s = 0; s < streams; s++) {
                        List<Event> events = new ArrayList<>(to - from + 1);
                        for (int i = from; i <= to; i++)
                            events.add(eventFor(s % SCHEMAS.length, i));
                        workload.pushBatch(streamName(s), events);
                    }
                }
                measurement.events = (long) eventsPerStream * streams;
            } else if (producers == 1) {
                for (int i = 1; i <= eventsPerStream; i++)
                    for (int s = 0; s < streams; s++)
                        workload.push(streamName(s), eventFor(s % SCHEMAS.length, i));
                measurement.events = (long) eventsPerStream * streams;
            } else {
                int perProducer = eventsPerStream / producers;
                CountDownLatch go = new CountDownLatch(1);
                CountDownLatch done = new CountDownLatch(producers);
                List<Throwable> failures = new ArrayList<>();
                for (int p = 0; p < producers; p++) {
                    final int from = p * perProducer + 1;
                    final int to = (p + 1) * perProducer;
                    new Thread(() -> {
                        try {
                            go.await();
                            for (int i = from; i <= to; i++)
                                for (int s = 0; s < streams; s++)
                                    workload.push(streamName(s), eventFor(s % SCHEMAS.length, i));
                        } catch (Throwable t) {
                            synchronized (failures) {
                                failures.add(t);
                            }
                        } finally {
                            done.countDown();
                        }
                    }).start();
                }
                go.countDown();
                Assert.assertTrue("producers must finish", done.await(30, TimeUnit.MINUTES));
                synchronized (failures) {
                    Assert.assertTrue("producers must not fail: " + failures, failures.isEmpty());
                }
                measurement.events = (long) perProducer * producers * streams;
            }

            measurement.handOffMs = (System.nanoTime() - start) / 1_000_000;
            workload.finish();
            measurement.totalMs = (System.nanoTime() - start) / 1_000_000;
            measurement.results = resultsSeen.get();
            measurement.eventBatches = workload.eventBatches();
            measurement.resultBatches = workload.resultBatches();
        } finally {
            workload.close();
        }
        return measurement;
    }

    private static void header(String title) {
        System.out.println();
        System.out.println("================================================================================"
                + "================");
        System.out.println("  " + title);
        System.out.println("================================================================================"
                + "================");
        System.out.println("  selectivity target: " + SELECTIVITY_PERCENT + "%"
                + ", value range: " + VALUE_RANGE);
        System.out.printf("%-8s %8s %6s %6s %6s %12s %13s %11s %10s %12s%n",
                "engine", "streams", "subs", "prod", "batch", "events", "results", "elapsed ms",
                "events/s", "records/s");
    }

    private static void row(Measurement m) {
        System.out.printf("%-8s %8d %6d %6d %6d %,12d %,13d %,11d %,10d %,12d%n",
                m.engine, m.streams, m.subscriptions, m.producers, m.batchSize,
                m.events, m.results, m.totalMs, m.ingestPerSecond(), m.recordsPerSecond());
    }

    private static void detail(Measurement m) {
        System.out.printf("  %s / %d streams / %d subscriptions / %d producer(s)%s%n",
                m.engine, m.streams, m.subscriptions, m.producers,
                m.batchSize > 1 ? " / batches of " + m.batchSize : "");
        System.out.printf("      setup (register + subscribe) : %,d ms%n", m.setupMs);
        System.out.printf("      events                       : %,d%n", m.events);
        System.out.printf("      results                      : %,d  (%.1f per event)%n",
                m.results, m.amplification());
        System.out.printf("      hand-off                     : %,d ms  (%,d events/s seen by the caller)%n",
                m.handOffMs, m.handOffPerSecond());
        System.out.printf("      fully applied                : %,d ms  (%,d events/s, %,d records/s)%n",
                m.totalMs, m.ingestPerSecond(), m.recordsPerSecond());
        if (m.eventBatches > 0)
            System.out.printf("      WAL batches                  : %,d for events, %,d for results%n",
                    m.eventBatches, m.resultBatches);
    }

    // -------------------------------------------------------------------------
    // large scale
    // -------------------------------------------------------------------------

    @Test
    public void largeScaleQueueEngine() throws Exception {
        Measurement m = measure("queue", LARGE_STREAMS, LARGE_SUBSCRIPTIONS,
                LARGE_EVENTS_PER_STREAM, 1, 1);
        header(LARGE_STREAMS + " streams / " + LARGE_SUBSCRIPTIONS + " subscriptions -- queue-based");
        row(m);
        System.out.println();
        detail(m);
    }

    @Test
    public void largeScaleDirectEngine() throws Exception {
        Measurement m = measure("direct", LARGE_STREAMS, LARGE_SUBSCRIPTIONS,
                LARGE_EVENTS_PER_STREAM, 1, 1);
        header(LARGE_STREAMS + " streams / " + LARGE_SUBSCRIPTIONS + " subscriptions -- direct");
        row(m);
        System.out.println();
        detail(m);
    }

    /** Many streams, many very selective subscriptions: the attention index carries the load. */
    @Test
    public void manyStreamsAndSelectiveSubscriptions() throws Exception {
        Measurement direct = measure("direct", LARGE_STREAMS, LARGE_SUBSCRIPTIONS,
                LARGE_EVENTS_PER_STREAM, 1, 1);
        Measurement queue = measure("queue", LARGE_STREAMS, LARGE_SUBSCRIPTIONS,
                LARGE_EVENTS_PER_STREAM, 1, 1);
        header(LARGE_STREAMS + " streams / " + LARGE_SUBSCRIPTIONS + " subscriptions");
        row(direct);
        row(queue);
        System.out.println();
        detail(direct);
        detail(queue);
    }

    /** How throughput moves as subscriptions are added, at the configured selectivity. */
    @Test
    public void sweepOverSubscriptionCountsAtLargeStreamCount() throws Exception {
        int max = LARGE_SUBSCRIPTIONS;
        int[] counts = {0, Math.max(1, max / 8), Math.max(2, max / 4), Math.max(3, max / 2), max};
        List<Measurement> measurements = new ArrayList<>();
        for (int subscriptions : counts) {
            measurements.add(measure("direct", LARGE_STREAMS, subscriptions, LARGE_EVENTS_PER_STREAM, 1, 1));
            measurements.add(measure("queue", LARGE_STREAMS, subscriptions, LARGE_EVENTS_PER_STREAM, 1, 1));
        }
        header("queue: " + LARGE_STREAMS + " streams, subscriptions 0 -> " + LARGE_SUBSCRIPTIONS);
        for (Measurement m : measurements)
            row(m);
        System.out.println();
        for (Measurement m : measurements)
            detail(m);
    }

    @Test
    public void largeScaleSweepOverSubscriptionCounts() throws Exception {
        int[] subscriptionCounts = {0, 50, 100, 200};
        List<Measurement> measurements = new ArrayList<>();
        for (int subscriptions : subscriptionCounts) {
            measurements.add(measure("direct", LARGE_STREAMS, subscriptions, LARGE_EVENTS_PER_STREAM, 1, 1));
            measurements.add(measure("queue", LARGE_STREAMS, subscriptions, LARGE_EVENTS_PER_STREAM, 1, 1));
        }
        header("sweep: " + LARGE_STREAMS + " streams, subscriptions 0 -> 200, "
                + LARGE_EVENTS_PER_STREAM + " events per stream");
        for (Measurement m : measurements)
            row(m);
        System.out.println();
        for (Measurement m : measurements)
            detail(m);
    }

    @Test
    public void largeScaleSweepOverStreamCounts() throws Exception {
        int totalEvents = LARGE_STREAMS * LARGE_EVENTS_PER_STREAM;
        int[] streamCounts = {10, 50, 100, 200};
        List<Measurement> measurements = new ArrayList<>();
        for (int streams : streamCounts) {
            int perStream = totalEvents / streams;
            measurements.add(measure("direct", streams, LARGE_SUBSCRIPTIONS, perStream, 1, 1));
            measurements.add(measure("queue", streams, LARGE_SUBSCRIPTIONS, perStream, 1, 1));
        }
        header("sweep: streams 10 -> 200 at " + LARGE_SUBSCRIPTIONS + " subscriptions, "
                + totalEvents + " events in total");
        for (Measurement m : measurements)
            row(m);
        System.out.println();
        for (Measurement m : measurements)
            detail(m);
    }

    @Test
    public void largeScaleQueueIngestVariants() throws Exception {
        List<Measurement> measurements = new ArrayList<>();
        measurements.add(measure("queue", LARGE_STREAMS, LARGE_SUBSCRIPTIONS, LARGE_EVENTS_PER_STREAM, 1, 1));
        measurements.add(measure("queue", LARGE_STREAMS, LARGE_SUBSCRIPTIONS, LARGE_EVENTS_PER_STREAM,
                PRODUCER_THREADS, 1));
        measurements.add(measure("queue", LARGE_STREAMS, LARGE_SUBSCRIPTIONS, LARGE_EVENTS_PER_STREAM, 1, 100));
        header("ingest variants at " + LARGE_STREAMS + " streams / " + LARGE_SUBSCRIPTIONS + " subscriptions");
        for (Measurement m : measurements)
            row(m);
        System.out.println();
        for (Measurement m : measurements)
            detail(m);
    }

    // -------------------------------------------------------------------------
    // the original small comparison, kept for reference
    // -------------------------------------------------------------------------

    @Test
    public void throughputOfTheQueueEngineWithFiftySubscriptions() throws Exception {
        Measurement m = measure("queue", 10, 50, EVENTS_PER_STREAM, 1, 1);
        header("10 streams / 50 subscriptions -- queue-based");
        row(m);
        System.out.println();
        detail(m);
    }

    @Test
    public void throughputOfTheDirectEngineWithFiftySubscriptions() throws Exception {
        Measurement m = measure("direct", 10, 50, EVENTS_PER_STREAM, 1, 1);
        header("10 streams / 50 subscriptions -- direct");
        row(m);
        System.out.println();
        detail(m);
    }

    @Test
    public void throughputOfTheQueueEngineWithoutSubscriptions() throws Exception {
        Measurement m = measure("queue", 10, 0, EVENTS_PER_STREAM, 1, 1);
        header("10 streams / no subscriptions -- queue-based");
        row(m);
        System.out.println();
        detail(m);
    }

    @Test
    public void throughputOfTheDirectEngineWithoutSubscriptions() throws Exception {
        Measurement m = measure("direct", 10, 0, EVENTS_PER_STREAM, 1, 1);
        header("10 streams / no subscriptions -- direct");
        row(m);
        System.out.println();
        detail(m);
    }
}

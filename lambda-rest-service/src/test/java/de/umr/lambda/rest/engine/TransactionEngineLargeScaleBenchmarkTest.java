package de.umr.lambda.rest.engine;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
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
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Ignore
@RunWith(SpringRunner.class)
@TestPropertySource(locations = "/application-test.properties")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public class TransactionEngineLargeScaleBenchmarkTest {

    private static final Path CHRONICLE_DIR   = Paths.get("./largeBenchDir/chronicle");
    private static final Path JEPC_DIR        = Paths.get("./largeBenchDir/jepc");
    private static final Path TRANSACTION_DIR = Paths.get("./largeBenchDir/transaction");
    private static final Path ROOT_DIR        = Paths.get("./largeBenchDir");

    private static final String BASE              = "http://localhost:8080/mock/large/";
    private static final int    STREAMS           = 1000;
    private static final int    QUERIES_PER_STREAM = 10;
    private static final int    TOTAL_QUERIES     = STREAMS * QUERIES_PER_STREAM;
    private static final int    N                 = 1000;

    private ChronicleEngine   chronicleEngine;
    private JEPCEngine        jepcEngine;
    private TransactionEngine engine;

    @Autowired
    LargeMockConfig.LargeMockController mock;



    private static String v(int i) { return "v" + i; }
    private static String g(int i) { return "g" + i; }
    private static String x(int i, int j) { return "x" + j + "s" + i; }



    private static EventSchema schemaForStream(int i) {
        int extraCount = i % 5;
        int total      = 2 + extraCount;
        Attribute[] attrs = new Attribute[total];
        attrs[0] = new Attribute(v(i), Attribute.DataType.INTEGER);
        attrs[1] = new Attribute(g(i), Attribute.DataType.INTEGER);
        for (int j = 0; j < extraCount; j++) {
            attrs[2 + j] = new Attribute(x(i, j), Attribute.DataType.INTEGER);
        }
        return new EventSchema(attrs);
    }



    private static String streamName(int i) {
        return String.format("STREAM_%04d", i);
    }

    private static String queryTag(int streamIdx, int t) {
        return String.format("Q%07d", streamIdx * QUERIES_PER_STREAM + t + 1);
    }



    private static String buildQuery(int i, int t) {
        String vi  = v(i);
        String gi  = g(i);
        switch (t) {
            case 0:
                return String.format(
                    "SELECT SUM(%s) AS sv FROM MATCH(%s:INTEGER) " +
                    "WHERE %s > 0 WINDOW(TIME 10 MILLISECONDS)",
                    vi, vi, vi);
            case 1:
                return String.format(
                    "SELECT AVG(%s) AS av FROM MATCH(%s:INTEGER) " +
                    "WHERE %s > 0 WINDOW(TIME 30 MILLISECONDS)",
                    vi, vi, vi);
            case 2:
                return String.format(
                    "SELECT SUM(%s) AS sv FROM MATCH(%s:INTEGER) " +
                    "WHERE %s > 100 AND %s < 400 WINDOW(TIME 15 MILLISECONDS)",
                    vi, vi, vi, vi);
            case 3:
                return String.format(
                    "SELECT AVG(%s) AS av FROM MATCH(%s:INTEGER) " +
                    "WHERE %s > 200 AND %s < 600 WINDOW(TIME 20 MILLISECONDS)",
                    vi, vi, vi, vi);
            case 4:
                return String.format(
                    "SELECT SUM(%s) AS sv FROM MATCH(%s:INTEGER, %s:INTEGER) " +
                    "WHERE %s > 300 AND %s < 700 WINDOW(TIME 10 MILLISECONDS)",
                    vi, vi, gi, vi, vi);
            case 5:
                return String.format(
                    "SELECT AVG(%s) AS av FROM MATCH(%s:INTEGER, %s:INTEGER) " +
                    "WHERE %s > 400 AND %s < 900 WINDOW(TIME 12 MILLISECONDS)",
                    vi, vi, gi, vi, vi);
            case 6:
                return String.format(
                    "SELECT SUM(%s) AS sv, %s FROM MATCH(%s:INTEGER, %s:INTEGER) " +
                    "WHERE %s > 0 GROUP BY %s WINDOW(TIME 10 MILLISECONDS)",
                    vi, gi, vi, gi, vi, gi);
            case 7:
                return String.format(
                    "SELECT AVG(%s) AS av, %s FROM MATCH(%s:INTEGER, %s:INTEGER) " +
                    "WHERE %s > 100 AND %s < 800 GROUP BY %s WINDOW(TIME 15 MILLISECONDS)",
                    vi, gi, vi, gi, vi, vi, gi);
            case 8:
                return String.format(
                    "SELECT SUM(%s) AS sv FROM MATCH(%s:INTEGER) " +
                    "WHERE %s > 50 AND %s < 950 WINDOW(TIME 25 MILLISECONDS)",
                    vi, vi, vi, vi);
            case 9:
                return String.format(
                    "SELECT AVG(%s) AS ag FROM MATCH(%s:INTEGER, %s:INTEGER) " +
                    "WHERE %s > 1 AND %s < 9 WINDOW(TIME 8 MILLISECONDS)",
                    gi, vi, gi, gi, gi);
            default:
                throw new IllegalArgumentException("Unknown query type: " + t);
        }
    }



    @Before
    public void setup() throws IOException, EPException {
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
        chronicleEngine = new ChronicleEngine(CHRONICLE_DIR);
        jepcEngine      = new JEPCEngine(JEPC_DIR);
        engine          = new TransactionEngine(TRANSACTION_DIR.toString(), chronicleEngine, jepcEngine);
        mock.reset();
    }

    @After
    public void teardown() throws Exception {
        engine.close();
        IOUtil.deleteDirectoryRecursively(ROOT_DIR);
    }



    @Test
    public void benchmarkThousandStreamsAndTenThousandQueries() throws Exception {

        System.out.printf("Registering %,d streams ...%n", STREAMS);
        long t0 = System.currentTimeMillis();
        for (int i = 0; i < STREAMS; i++) {
            engine.registerStream(streamName(i), schemaForStream(i));
        }
        System.out.printf("  done in %,d ms%n", System.currentTimeMillis() - t0);

        System.out.printf("Registering %,d queries ...%n", TOTAL_QUERIES);
        t0 = System.currentTimeMillis();
        for (int i = 0; i < STREAMS; i++) {
            for (int t = 0; t < QUERIES_PER_STREAM; t++) {
                String tag   = queryTag(i, t);
                String query = buildQuery(i, t);
                String url   = BASE + tag.toLowerCase();
                engine.subscribe(tag, query, url);
            }
        }
        System.out.printf("  done in %,d ms%n", System.currentTimeMillis() - t0);

        AtomicLong totalResults = new AtomicLong();
        List<AtomicLong> sinkCounters = new ArrayList<>(TOTAL_QUERIES);
        for (int i = 0; i < STREAMS; i++) {
            for (int t = 0; t < QUERIES_PER_STREAM; t++) {
                AtomicLong counter = new AtomicLong();
                sinkCounters.add(counter);
                String tag = queryTag(i, t);
                jepcEngine.registerSink(tag, event -> {
                    counter.incrementAndGet();
                    totalResults.incrementAndGet();
                });
            }
        }

        System.out.printf("Pushing %,d events (%,d per stream) ...%n", (long) STREAMS * N, N);
        long pushStart = System.currentTimeMillis();

        for (int i = 1; i <= N; i++) {
            int gVal = (i % 10) + 1;

            for (int s = 0; s < STREAMS; s++) {
                int extraCount = s % 5;
                int total      = 3 + extraCount;
                Object[] payload = new Object[total];
                payload[0] = i;
                payload[1] = gVal;
                for (int j = 0; j < extraCount; j++) {
                    payload[2 + j] = (i * (j + 1)) % 1000 + 1;
                }
                engine.pushEvent(streamName(s), new SimpleEvent(payload, (long) i));
            }
        }

        long elapsedMs   = Math.max(1, System.currentTimeMillis() - pushStart);
        long totalPushed = (long) STREAMS * N;
        long throughput  = totalPushed * 1000L / elapsedMs;

        System.out.printf("%n============================================%n");
        System.out.printf("=== LARGE-SCALE BENCHMARK RESULTS        ===%n");
        System.out.printf("============================================%n");
        System.out.printf("Streams              : %,d%n",    STREAMS);
        System.out.printf("Queries              : %,d%n",    TOTAL_QUERIES);
        System.out.printf("Events per stream    : %,d%n",    N);
        System.out.printf("Total events pushed  : %,d%n",    totalPushed);
        System.out.printf("Push elapsed         : %,d ms%n", elapsedMs);
        System.out.printf("Push throughput      : %,d events/s%n", throughput);
        System.out.printf("Total query results  : %,d%n",    totalResults.get());
        System.out.printf("HTTP mock hits       : %,d%n",    mock.totalCount());
        System.out.printf("%n--- Per-query results (first 30) ---%n");
        for (int q = 0; q < Math.min(30, TOTAL_QUERIES); q++) {
            System.out.printf("  %s : %,d results%n", String.format("Q%07d", q + 1), sinkCounters.get(q).get());
        }
        if (TOTAL_QUERIES > 30) {
            System.out.printf("  ... (%,d more queries not shown)%n", TOTAL_QUERIES - 30);
        }
        System.out.printf("%n--- Per-stream result totals (first 20 streams) ---%n");
        for (int s = 0; s < Math.min(20, STREAMS); s++) {
            long streamTotal = 0;
            for (int t = 0; t < QUERIES_PER_STREAM; t++) {
                streamTotal += sinkCounters.get(s * QUERIES_PER_STREAM + t).get();
            }
            System.out.printf("  %s : %,d total results across %d queries%n",
                    streamName(s), streamTotal, QUERIES_PER_STREAM);
        }
        System.out.printf("============================================%n");
    }



    @TestConfiguration
    public static class LargeMockConfig {

        @RestController
        @RequestMapping("/mock/large")
        public static class LargeMockController {

            private final ConcurrentHashMap<String, AtomicLong> counters = new ConcurrentHashMap<>();

            @PostMapping("/{key}")
            public void receive(@PathVariable String key, @RequestBody String body) {
                counters.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
            }

            public long totalCount() {
                return counters.values().stream().mapToLong(AtomicLong::get).sum();
            }

            public void reset() {
                counters.clear();
            }
        }
    }
}

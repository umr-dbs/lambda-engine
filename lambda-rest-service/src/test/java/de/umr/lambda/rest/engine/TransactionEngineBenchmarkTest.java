package de.umr.lambda.rest.engine;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import org.junit.*;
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
public class TransactionEngineBenchmarkTest {

    private static final Path CHRONICLE_DIR   = Paths.get("./benchDir/chronicle");
    private static final Path JEPC_DIR        = Paths.get("./benchDir/jepc");
    private static final Path TRANSACTION_DIR = Paths.get("./benchDir/transaction");
    private static final Path ROOT_DIR        = Paths.get("./benchDir");

    private static final String BASE = "http://localhost:8080/mock/bench/";

    // 100 000 events per stream × 12 streams = 1 200 000 total
    private static final int N       = 5_000_000;
    private static final int STREAMS = 12;
    private static final int QUERIES = 60;

    private ChronicleEngine   chronicleEngine;
    private JEPCEngine        jepcEngine;
    private TransactionEngine engine;

    @Autowired
    MockConfig.MockController mock;


    private static final EventSchema SCHEMA_SENSOR = new EventSchema(
            new Attribute("reading",  Attribute.DataType.INTEGER),
            new Attribute("sensorId", Attribute.DataType.INTEGER),
            new Attribute("quality",  Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_TRADE = new EventSchema(
            new Attribute("price",    Attribute.DataType.INTEGER),
            new Attribute("qty",      Attribute.DataType.INTEGER),
            new Attribute("traderId", Attribute.DataType.INTEGER),
            new Attribute("marketId", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_WEATHER = new EventSchema(
            new Attribute("temp",      Attribute.DataType.INTEGER),
            new Attribute("humidity",  Attribute.DataType.INTEGER),
            new Attribute("pressure",  Attribute.DataType.INTEGER),
            new Attribute("windSpeed", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_VEHICLE = new EventSchema(
            new Attribute("speed",     Attribute.DataType.INTEGER),
            new Attribute("distance",  Attribute.DataType.INTEGER),
            new Attribute("fuelLevel", Attribute.DataType.INTEGER),
            new Attribute("rpm",       Attribute.DataType.INTEGER),
            new Attribute("gear",      Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_NETWORK = new EventSchema(
            new Attribute("latency",     Attribute.DataType.INTEGER),
            new Attribute("bandwidth",   Attribute.DataType.INTEGER),
            new Attribute("packetLoss",  Attribute.DataType.INTEGER),
            new Attribute("nodeId",      Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_POWER = new EventSchema(
            new Attribute("voltage",   Attribute.DataType.INTEGER),
            new Attribute("current",   Attribute.DataType.INTEGER),
            new Attribute("power",     Attribute.DataType.INTEGER),
            new Attribute("frequency", Attribute.DataType.INTEGER),
            new Attribute("phase",     Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_HEALTH = new EventSchema(
            new Attribute("heartRate",  Attribute.DataType.INTEGER),
            new Attribute("systolic",   Attribute.DataType.INTEGER),
            new Attribute("oxygen",     Attribute.DataType.INTEGER),
            new Attribute("bodyTemp",   Attribute.DataType.INTEGER),
            new Attribute("steps",      Attribute.DataType.INTEGER),
            new Attribute("calories",   Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_FACTORY = new EventSchema(
            new Attribute("temperature", Attribute.DataType.INTEGER),
            new Attribute("vibration",   Attribute.DataType.INTEGER),
            new Attribute("pressure",    Attribute.DataType.INTEGER),
            new Attribute("speed",       Attribute.DataType.INTEGER),
            new Attribute("output",      Attribute.DataType.INTEGER),
            new Attribute("quality",     Attribute.DataType.INTEGER),
            new Attribute("waste",       Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_FINANCE = new EventSchema(
            new Attribute("open",   Attribute.DataType.INTEGER),
            new Attribute("close",  Attribute.DataType.INTEGER),
            new Attribute("high",   Attribute.DataType.INTEGER),
            new Attribute("low",    Attribute.DataType.INTEGER),
            new Attribute("volume", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_LOGISTICS = new EventSchema(
            new Attribute("weight",   Attribute.DataType.INTEGER),
            new Attribute("distance", Attribute.DataType.INTEGER),
            new Attribute("duration", Attribute.DataType.INTEGER),
            new Attribute("cost",     Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_ENERGY = new EventSchema(
            new Attribute("consumption", Attribute.DataType.INTEGER),
            new Attribute("production",  Attribute.DataType.INTEGER),
            new Attribute("storage",     Attribute.DataType.INTEGER),
            new Attribute("efficiency",  Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_RETAIL = new EventSchema(
            new Attribute("price",    Attribute.DataType.INTEGER),
            new Attribute("discount", Attribute.DataType.INTEGER),
            new Attribute("stock",    Attribute.DataType.INTEGER),
            new Attribute("sales",    Attribute.DataType.INTEGER),
            new Attribute("returns",  Attribute.DataType.INTEGER)
    );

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
    public void benchmarkMillionEventsWithSixtyConsumers() throws Exception {


        engine.registerStream("S_SENSOR",   SCHEMA_SENSOR);
        engine.registerStream("S_TRADE",    SCHEMA_TRADE);
        engine.registerStream("S_WEATHER",  SCHEMA_WEATHER);
        engine.registerStream("S_VEHICLE",  SCHEMA_VEHICLE);
        engine.registerStream("S_NETWORK",  SCHEMA_NETWORK);
        engine.registerStream("S_POWER",    SCHEMA_POWER);
        engine.registerStream("S_HEALTH",   SCHEMA_HEALTH);
        engine.registerStream("S_FACTORY",  SCHEMA_FACTORY);
        engine.registerStream("S_FINANCE",  SCHEMA_FINANCE);
        engine.registerStream("S_LOGISTICS",SCHEMA_LOGISTICS);
        engine.registerStream("S_ENERGY",   SCHEMA_ENERGY);
        engine.registerStream("S_RETAIL",   SCHEMA_RETAIL);



        subscribe("Q01", "SELECT SUM(reading) AS sum_r FROM MATCH(reading:INTEGER, sensorId:INTEGER, quality:INTEGER) WHERE reading > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q01");
        subscribe("Q02", "SELECT AVG(reading) AS avg_r FROM MATCH(reading:INTEGER, sensorId:INTEGER, quality:INTEGER) WHERE reading > 20000 AND reading < 80000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q02");
        subscribe("Q03", "SELECT SUM(reading) AS sum_r FROM MATCH(reading:INTEGER, sensorId:INTEGER, quality:INTEGER) WHERE reading > 5000 AND reading < 30000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q03");
        subscribe("Q04", "SELECT SUM(reading) AS sum_r, sensorId FROM MATCH(reading:INTEGER, sensorId:INTEGER) WHERE reading > 10000 AND reading < 90000 GROUP BY sensorId WINDOW(TIME 15 MILLISECONDS)", BASE + "q04");
        subscribe("Q05", "SELECT AVG(quality) AS avg_q FROM MATCH(quality:INTEGER) WHERE quality > 0 WINDOW(TIME 8 MILLISECONDS)", BASE + "q05");

        subscribe("Q06", "SELECT SUM(price) AS sum_p FROM MATCH(price:INTEGER, qty:INTEGER) WHERE price > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q06");
        subscribe("Q07", "SELECT AVG(price) AS avg_p FROM MATCH(price:INTEGER, qty:INTEGER) WHERE price > 30000 AND price < 70000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q07");
        subscribe("Q08", "SELECT SUM(qty)   AS sum_q FROM MATCH(price:INTEGER, qty:INTEGER) WHERE qty > 15000 AND qty < 85000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q08");
        subscribe("Q09", "SELECT SUM(price) AS sum_p, traderId FROM MATCH(price:INTEGER, traderId:INTEGER) WHERE price > 40000 AND price < 95000 GROUP BY traderId WINDOW(TIME 10 MILLISECONDS)", BASE + "q09");
        subscribe("Q10", "SELECT AVG(qty) AS avg_q, marketId FROM MATCH(qty:INTEGER, marketId:INTEGER) WHERE qty > 25000 AND qty < 75000 GROUP BY marketId WINDOW(TIME 20 MILLISECONDS)", BASE + "q10");

        subscribe("Q11", "SELECT SUM(temp) AS sum_t FROM MATCH(temp:INTEGER, humidity:INTEGER) WHERE temp > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q11");
        subscribe("Q12", "SELECT AVG(humidity) AS avg_h FROM MATCH(temp:INTEGER, humidity:INTEGER) WHERE humidity > 20000 AND humidity < 80000 WINDOW(TIME 12 MILLISECONDS)", BASE + "q12");
        subscribe("Q13", "SELECT SUM(pressure) AS sum_pr FROM MATCH(pressure:INTEGER, windSpeed:INTEGER) WHERE pressure > 10000 AND pressure < 60000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q13");
        subscribe("Q14", "SELECT AVG(windSpeed) AS avg_ws FROM MATCH(pressure:INTEGER, windSpeed:INTEGER) WHERE windSpeed > 35000 AND windSpeed < 90000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q14");

        subscribe("Q15", "SELECT SUM(speed) AS sum_s FROM MATCH(speed:INTEGER, distance:INTEGER) WHERE speed > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q15");
        subscribe("Q16", "SELECT AVG(rpm)   AS avg_rpm FROM MATCH(rpm:INTEGER, fuelLevel:INTEGER) WHERE rpm > 25000 AND rpm < 75000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q16");
        subscribe("Q17", "SELECT SUM(fuelLevel) AS sum_fl FROM MATCH(fuelLevel:INTEGER, gear:INTEGER) WHERE fuelLevel > 5000 AND fuelLevel < 50000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q17");
        subscribe("Q18", "SELECT SUM(speed) AS sum_s, gear FROM MATCH(speed:INTEGER, gear:INTEGER) WHERE speed > 30000 AND speed < 70000 GROUP BY gear WINDOW(TIME 10 MILLISECONDS)", BASE + "q18");

        subscribe("Q19", "SELECT AVG(latency) AS avg_l FROM MATCH(latency:INTEGER, bandwidth:INTEGER) WHERE latency > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q19");
        subscribe("Q20", "SELECT SUM(bandwidth) AS sum_bw FROM MATCH(latency:INTEGER, bandwidth:INTEGER) WHERE bandwidth > 40000 AND bandwidth < 90000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q20");
        subscribe("Q21", "SELECT SUM(packetLoss) AS sum_pl FROM MATCH(packetLoss:INTEGER, nodeId:INTEGER) WHERE packetLoss > 1000 AND packetLoss < 20000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q21");
        subscribe("Q22", "SELECT AVG(bandwidth) AS avg_bw, nodeId FROM MATCH(bandwidth:INTEGER, nodeId:INTEGER) WHERE bandwidth > 20000 AND bandwidth < 80000 GROUP BY nodeId WINDOW(TIME 12 MILLISECONDS)", BASE + "q22");

        subscribe("Q23", "SELECT SUM(voltage) AS sum_v FROM MATCH(voltage:INTEGER, current:INTEGER) WHERE voltage > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q23");
        subscribe("Q24", "SELECT AVG(current) AS avg_c FROM MATCH(voltage:INTEGER, current:INTEGER) WHERE current > 15000 AND current < 65000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q24");
        subscribe("Q25", "SELECT SUM(power)   AS sum_pw FROM MATCH(power:INTEGER, frequency:INTEGER) WHERE power > 50000 AND power < 95000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q25");
        subscribe("Q26", "SELECT SUM(voltage) AS sum_v, phase FROM MATCH(voltage:INTEGER, phase:INTEGER) WHERE voltage > 20000 AND voltage < 80000 GROUP BY phase WINDOW(TIME 10 MILLISECONDS)", BASE + "q26");

        subscribe("Q27", "SELECT SUM(steps) AS sum_st FROM MATCH(steps:INTEGER, calories:INTEGER) WHERE steps > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q27");
        subscribe("Q28", "SELECT AVG(heartRate) AS avg_hr FROM MATCH(heartRate:INTEGER, systolic:INTEGER) WHERE heartRate > 20000 AND heartRate < 80000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q28");
        subscribe("Q29", "SELECT SUM(calories) AS sum_cal FROM MATCH(steps:INTEGER, calories:INTEGER) WHERE calories > 30000 AND calories < 90000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q29");
        subscribe("Q30", "SELECT AVG(oxygen) AS avg_o FROM MATCH(oxygen:INTEGER, bodyTemp:INTEGER) WHERE oxygen > 10000 AND oxygen < 70000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q30");

        subscribe("Q31", "SELECT SUM(output) AS sum_out FROM MATCH(output:INTEGER, waste:INTEGER) WHERE output > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q31");
        subscribe("Q32", "SELECT AVG(temperature) AS avg_t FROM MATCH(temperature:INTEGER, vibration:INTEGER) WHERE temperature > 25000 AND temperature < 75000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q32");
        subscribe("Q33", "SELECT SUM(waste) AS sum_w FROM MATCH(output:INTEGER, waste:INTEGER) WHERE waste > 10000 AND waste < 60000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q33");
        subscribe("Q34", "SELECT SUM(output) AS sum_out, quality FROM MATCH(output:INTEGER, quality:INTEGER) WHERE output > 40000 AND output < 90000 GROUP BY quality WINDOW(TIME 10 MILLISECONDS)", BASE + "q34");
        subscribe("Q35", "SELECT AVG(vibration) AS avg_vib FROM MATCH(vibration:INTEGER, pressure:INTEGER) WHERE vibration > 5000 AND vibration < 55000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q35");

        subscribe("Q36", "SELECT SUM(volume) AS sum_vol FROM MATCH(open:INTEGER, close:INTEGER, volume:INTEGER) WHERE volume > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q36");
        subscribe("Q37", "SELECT AVG(high) AS avg_h FROM MATCH(high:INTEGER, low:INTEGER) WHERE high > 30000 AND high < 80000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q37");
        subscribe("Q38", "SELECT SUM(close) AS sum_cl FROM MATCH(open:INTEGER, close:INTEGER) WHERE close > 40000 AND close < 85000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q38");
        subscribe("Q39", "SELECT AVG(low) AS avg_lo FROM MATCH(high:INTEGER, low:INTEGER) WHERE low > 5000 AND low < 45000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q39");

        subscribe("Q40", "SELECT SUM(cost) AS sum_c FROM MATCH(weight:INTEGER, distance:INTEGER, cost:INTEGER) WHERE cost > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q40");
        subscribe("Q41", "SELECT AVG(weight) AS avg_d FROM MATCH(weight:INTEGER, cost:INTEGER) WHERE weight > 15000 AND weight < 65000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q41");
        subscribe("Q42", "SELECT SUM(weight) AS sum_w FROM MATCH(weight:INTEGER, distance:INTEGER) WHERE weight > 30000 AND weight < 80000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q42");

        subscribe("Q43", "SELECT SUM(consumption) AS sum_con FROM MATCH(consumption:INTEGER, production:INTEGER) WHERE consumption > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q43");
        subscribe("Q44", "SELECT AVG(efficiency) AS avg_eff FROM MATCH(storage:INTEGER, efficiency:INTEGER) WHERE efficiency > 20000 AND efficiency < 80000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q44");
        subscribe("Q45", "SELECT SUM(production) AS sum_prod FROM MATCH(consumption:INTEGER, production:INTEGER) WHERE production > 35000 AND production < 90000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q45");

        subscribe("Q46", "SELECT SUM(sales) AS sum_sal FROM MATCH(price:INTEGER, sales:INTEGER) WHERE sales > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q46");
        subscribe("Q47", "SELECT AVG(price) AS avg_p FROM MATCH(price:INTEGER, discount:INTEGER) WHERE price > 15000 AND price < 65000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q47");
        subscribe("Q48", "SELECT SUM(stock) AS sum_st FROM MATCH(stock:INTEGER, returns:INTEGER) WHERE stock > 25000 AND stock < 75000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q48");
        subscribe("Q49", "SELECT AVG(discount) AS avg_d FROM MATCH(price:INTEGER, discount:INTEGER) WHERE discount > 5000 AND discount < 45000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q49");

        subscribe("Q50", "SELECT SUM(pressure) AS sum_pr FROM MATCH(pressure:INTEGER) WHERE pressure > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q50");
        subscribe("Q51", "SELECT AVG(pressure) AS avg_pr FROM MATCH(pressure:INTEGER) WHERE pressure > 20000 AND pressure < 70000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q51");

        subscribe("Q52", "SELECT SUM(speed) AS sum_s FROM MATCH(speed:INTEGER) WHERE speed > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q52");
        subscribe("Q53", "SELECT AVG(speed) AS avg_s FROM MATCH(speed:INTEGER) WHERE speed > 30000 AND speed < 80000 WINDOW(TIME 20 MILLISECONDS)", BASE + "q53");

        subscribe("Q54", "SELECT SUM(quality) AS sum_q FROM MATCH(quality:INTEGER) WHERE quality > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q54");
        subscribe("Q55", "SELECT AVG(quality) AS avg_q FROM MATCH(reading:INTEGER, quality:INTEGER) WHERE reading > 25000 AND reading < 75000 WINDOW(TIME 10 MILLISECONDS)", BASE + "q55");

        subscribe("Q56", "SELECT SUM(price) AS sum_p FROM MATCH(price:INTEGER) WHERE price > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q56");
        subscribe("Q57", "SELECT AVG(price) AS avg_p FROM MATCH(price:INTEGER) WHERE price > 10000 AND price < 60000 WINDOW(TIME 25 MILLISECONDS)", BASE + "q57");

        subscribe("Q58", "SELECT SUM(distance) AS sum_d FROM MATCH(distance:INTEGER) WHERE distance > 0 WINDOW(TIME 10 MILLISECONDS)", BASE + "q58");
        subscribe("Q59", "SELECT AVG(distance) AS avg_d FROM MATCH(distance:INTEGER) WHERE distance > 20000 AND distance < 70000 WINDOW(TIME 15 MILLISECONDS)", BASE + "q59");

        subscribe("Q60", "SELECT AVG(reading) AS avg_r FROM MATCH(reading:INTEGER) WHERE reading > 5000 AND reading < 95000 WINDOW(TIME 30 MILLISECONDS)", BASE + "q60");


        AtomicLong totalResults = new AtomicLong();
        List<AtomicLong> sinkCounters = new ArrayList<>();
        for (int q = 1; q <= QUERIES; q++) {
            AtomicLong counter = new AtomicLong();
            sinkCounters.add(counter);
            String tag = String.format("Q%02d", q);
            jepcEngine.registerSink(tag, event -> {
                counter.incrementAndGet();
                totalResults.incrementAndGet();
            });
        }


        long pushStart = System.currentTimeMillis();

        for (int i = 1; i <= N; i++) {
            int sid  = (i % 5)  + 1;
            int tid  = (i % 4)  + 1;
            int mid  = (i % 3)  + 1;
            int gear = (i % 6)  + 1;
            int nid  = (i % 10) + 1;
            int ph   = (i % 3)  + 1;
            int qual = (i % 4)  + 1;
            int comp = N - i + 1;

            engine.pushEvent("S_SENSOR",    new SimpleEvent(new Object[]{i,    sid,  qual},                    (long) i));
            engine.pushEvent("S_TRADE",     new SimpleEvent(new Object[]{i,    comp, tid,   mid},              (long) i));
            engine.pushEvent("S_WEATHER",   new SimpleEvent(new Object[]{i,    comp, i,     comp},             (long) i));
            engine.pushEvent("S_VEHICLE",   new SimpleEvent(new Object[]{i,    comp, i,     comp, gear},       (long) i));
            engine.pushEvent("S_NETWORK",   new SimpleEvent(new Object[]{i,    comp, i/10,  nid},              (long) i));
            engine.pushEvent("S_POWER",     new SimpleEvent(new Object[]{i,    comp, i,     comp, ph},         (long) i));
            engine.pushEvent("S_HEALTH",    new SimpleEvent(new Object[]{i,    comp, i,     comp, i,    comp}, (long) i));
            engine.pushEvent("S_FACTORY",   new SimpleEvent(new Object[]{i,    comp, i,     comp, i,    qual, comp}, (long) i));
            engine.pushEvent("S_FINANCE",   new SimpleEvent(new Object[]{i,    comp, i + 1, i - 1, i},         (long) i));
            engine.pushEvent("S_LOGISTICS", new SimpleEvent(new Object[]{i,    comp, i,     comp},             (long) i));
            engine.pushEvent("S_ENERGY",    new SimpleEvent(new Object[]{i,    comp, i,     comp},             (long) i));
            engine.pushEvent("S_RETAIL",    new SimpleEvent(new Object[]{i,    i%50, comp,  i,    comp},       (long) i));
        }

        long elapsedMs  = Math.max(1, System.currentTimeMillis() - pushStart);
        long totalPushed = (long) STREAMS * N;
        long throughput  = totalPushed * 1000 / elapsedMs;


        System.out.printf("==============================%n");
        System.out.printf("=== BENCHMARK RESULTS       ===%n");
        System.out.printf("==============================%n");
        System.out.printf("Streams              : %d%n",    STREAMS);
        System.out.printf("Events per stream    : %,d%n",   N);
        System.out.printf("Total events pushed  : %,d%n",   totalPushed);
        System.out.printf("Elapsed time         : %,d ms%n",elapsedMs);
        System.out.printf("Throughput           : %,d events/s%n", throughput);
        System.out.printf("Total query results  : %,d%n",   totalResults.get());
        System.out.printf("%n--- Per-query results ---%n");
        for (int q = 1; q <= QUERIES; q++) {
            System.out.printf("  Q%02d : %,d results%n", q, sinkCounters.get(q - 1).get());
        }
        System.out.printf("==============================%n");
    }

    private void subscribe(String tag, String query, String url) throws EPException, IOException {
        engine.subscribe(tag, query, url);
    }

    @TestConfiguration
    public static class MockConfig {

        @RestController
        @RequestMapping("/mock/bench")
        public static class MockController {

            private final ConcurrentHashMap<String, AtomicLong> counters = new ConcurrentHashMap<>();

            @PostMapping("/{key}")
            public void receive(@PathVariable String key, @RequestBody String body) {
                counters.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
            }


            public void reset() {
                counters.clear();
            }
        }
    }
}

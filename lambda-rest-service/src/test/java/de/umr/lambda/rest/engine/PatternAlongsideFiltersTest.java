package de.umr.lambda.rest.engine;

import de.umr.chronicledb.io.util.IOUtil;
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


public class PatternAlongsideFiltersTest {

    private static final Path ROOT = Paths.get("./testDirPatternAlongsideFilters");
    private static final String URL = "http://localhost:1/unused/";
    private static final String MATCH = "MATCH(cardId:INTEGER, txnType:INTEGER, amount:LONG)";
    private static final EventSchema CARD = new EventSchema(
            new Attribute("cardId", Attribute.DataType.INTEGER),
            new Attribute("txnType", Attribute.DataType.INTEGER),
            new Attribute("amount", Attribute.DataType.LONG));

    private static final String BIG = "SELECT * FROM " + MATCH + " WHERE txnType = 1 AND amount > 5000";
    private static final String BURST = "SELECT * FROM (SELECT cardId, SUM(amount) AS total FROM " + MATCH
            + " WHERE txnType = 1 GROUP BY cardId WINDOW(TIME 1000 MILLISECONDS)) AS INNER WHERE total > 20000";
    private static final String PIN = "SELECT cardId FROM " + MATCH
            + " MATCH_RECOGNIZE(MEASURES A.cardId AS cardId PATTERN A B C"
            + " DEFINE A AS txnType = 9, B AS txnType = 9, C AS txnType = 9"
            + " PARTITION BY cardId WITHIN 5000 MILLISECONDS)";

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private QueueBasedTransactionalEngine engine;

    @Before
    public void setup() throws Exception {
        IOUtil.deleteDirectoryRecursively(ROOT);
        chronicleEngine = new ChronicleEngine(ROOT.resolve("chronicle"));
        jepcEngine = new JEPCEngine(ROOT.resolve("jepc"));
        engine = new QueueBasedTransactionalEngine(ROOT.resolve("tx").toString(), chronicleEngine, jepcEngine);
    }

    @After
    public void teardown() throws Exception {
        engine.close();
        IOUtil.deleteDirectoryRecursively(ROOT);
    }

    private long count(String stream) throws IOException {
        return engine.getEventCount(stream);
    }


    private void pushOrdinaryTraffic(int n) throws Exception {
        for (int i = 0; i < n; i++) {
            int type = 1 + (i % 3);   // 1, 2, 3 - never 9
            engine.pushEvent("CARD_EVENTS", new SimpleEvent(
                    new Object[]{1 + (i % 25), type, 20L + (i % 2000)}, 1_000_000L + i * 50L));
        }
        engine.awaitApplied();
    }

    @Test
    public void patternAloneDoesNotFireOnOrdinaryTraffic() throws Exception {
        engine.registerStream("CARD_EVENTS", CARD);
        engine.subscribe("PIN_STREAK", PIN, URL);
        pushOrdinaryTraffic(300);
        System.out.println("ALONE   pin=" + count("PIN_STREAK"));
        Assert.assertEquals("no txnType 9 was sent, so nothing may match", 0, count("PIN_STREAK"));
    }

    @Test
    public void patternBesideTheDemoFiltersDoesNotFireOnOrdinaryTraffic() throws Exception {
        engine.registerStream("CARD_EVENTS", CARD);
        engine.subscribe("BIG_WITHDRAWAL", BIG, URL);
        engine.subscribe("SPENDING_BURST", BURST, URL);
        engine.subscribe("PIN_STREAK", PIN, URL);
        pushOrdinaryTraffic(300);
        System.out.println("BESIDE  pin=" + count("PIN_STREAK") + " big=" + count("BIG_WITHDRAWAL")
                + " burst=" + count("SPENDING_BURST"));
        Assert.assertEquals("no txnType 9 was sent, so nothing may match", 0, count("PIN_STREAK"));
    }


    @Test
    public void patternSurvivesARestartWithoutTurningIntoAPassthrough() throws Exception {
        engine.registerStream("CARD_EVENTS", CARD);
        engine.subscribe("BIG_WITHDRAWAL", BIG, URL);
        engine.subscribe("SPENDING_BURST", BURST, URL);
        engine.subscribe("PIN_STREAK", PIN, URL);
        pushOrdinaryTraffic(100);
        long before = count("PIN_STREAK");

        engine.close();
        chronicleEngine = new ChronicleEngine(ROOT.resolve("chronicle"));
        jepcEngine = new JEPCEngine(ROOT.resolve("jepc"));
        engine = new QueueBasedTransactionalEngine(ROOT.resolve("tx").toString(), chronicleEngine, jepcEngine);

        pushOrdinaryTraffic(300);
        long after = count("PIN_STREAK");
        System.out.println("RESTART pin before=" + before + " after=" + after
                + " queries=" + jepcEngine.getQueries().keySet());
        Assert.assertEquals("nothing before the restart", 0, before);
        Assert.assertEquals("and still nothing after it", 0, after);
    }

    @Test
    public void patternStillFiresOnARealStreak() throws Exception {
        engine.registerStream("CARD_EVENTS", CARD);
        engine.subscribe("BIG_WITHDRAWAL", BIG, URL);
        engine.subscribe("SPENDING_BURST", BURST, URL);
        engine.subscribe("PIN_STREAK", PIN, URL);
        long t = 5_000_000L;
        for (int i = 0; i < 3; i++)
            engine.pushEvent("CARD_EVENTS", new SimpleEvent(new Object[]{7, 9, 0L}, t + i * 10));
        engine.pushEvent("CARD_EVENTS", new SimpleEvent(new Object[]{7, 1, 100L}, t + 100));
        engine.awaitApplied();
        System.out.println("STREAK  pin=" + count("PIN_STREAK"));
        Assert.assertEquals("three PIN failures on one card must match once", 1, count("PIN_STREAK"));
    }
}

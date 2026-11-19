package de.umr.lambda.rest.engine;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * A subscription whose query cannot be built must leave the engine exactly as it found it.
 *
 * Before the validation gate, registering a consumer wired the query into the live engine as it
 * went. An operator that threw half way left a dispatch entry behind with no callback, and every
 * later insert for that schema failed with a null callback - permanently, and for streams created
 * afterwards too, because subscriptions bind by schema.
 */
public class BadSubscriptionDoesNotPoisonTest {

    private static final Path ROOT = Paths.get("./testDirBadSubscription");
    private static final String URL = "http://localhost:1/unused/";

    private static final EventSchema SCHEMA = new EventSchema(
            new Attribute("a", Attribute.DataType.INTEGER),
            new Attribute("b", Attribute.DataType.INTEGER));
    private static final String MATCH = "MATCH(a:INTEGER, b:INTEGER)";

    /** Fails inside the pattern matcher: B refers to A's attribute, which cannot be resolved. */
    private static final String UNBUILDABLE =
            "SELECT a FROM " + MATCH + " MATCH_RECOGNIZE(MEASURES A.a AS a PATTERN A B"
                    + " DEFINE A AS b > 0, B AS a = A.b WITHIN 5000 MILLISECONDS)";

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private QueueBasedTransactionalEngine engine;

    @Before
    public void setup() throws Exception {
        IOUtil.deleteDirectoryRecursively(ROOT);
        chronicleEngine = new ChronicleEngine(ROOT.resolve("chronicle"));
        jepcEngine = new JEPCEngine(ROOT.resolve("jepc"));
        engine = new QueueBasedTransactionalEngine(
                ROOT.resolve("tx").toString(), chronicleEngine, jepcEngine);
    }

    @After
    public void teardown() throws Exception {
        try {
            engine.close();
        } catch (Exception ignored) {
            // must not mask the real failure
        }
        IOUtil.deleteDirectoryRecursively(ROOT);
    }

    private void push(String stream, int a, long t) throws Exception {
        engine.pushEvent(stream, new SimpleEvent(new Object[]{a, 1}, t));
        engine.awaitApplied();
    }

    @Test
    public void aRejectedSubscriptionLeavesTheSchemaWritable() throws Exception {
        engine.registerStream("POISON_ME", SCHEMA);
        push("POISON_ME", 1, 1_000L);
        Assert.assertEquals(1, engine.getEventCount("POISON_ME"));

        engine.subscribe("GOOD_SUB", "SELECT * FROM " + MATCH + " WHERE b > 0", URL);
        push("POISON_ME", 2, 2_000L);

        try {
            engine.subscribe("BAD_SUB", UNBUILDABLE, URL);
            Assert.fail("the unbuildable query must be rejected");
        } catch (Exception expected) {
            System.out.println("rejected as expected: " + expected.getMessage());
        }

        push("POISON_ME", 3, 3_000L);
        Assert.assertEquals("writes must survive a rejected subscription",
                3, engine.getEventCount("POISON_ME"));

        engine.registerStream("BORN_AFTER", SCHEMA);
        push("BORN_AFTER", 9, 4_000L);
        Assert.assertEquals("a stream created after the rejection must work",
                1, engine.getEventCount("BORN_AFTER"));

        Assert.assertTrue("the good subscription must still exist",
                jepcEngine.getQueries().containsKey("GOOD_SUB"));
        Assert.assertTrue("the good subscription must still produce results",
                engine.getEventCount("GOOD_SUB") > 0);

        Assert.assertFalse("no result stream for the rejected tag",
                chronicleEngine.streamExists("BAD_SUB"));
        Assert.assertFalse("no query registered for the rejected tag",
                jepcEngine.getQueries().containsKey("BAD_SUB"));

        System.out.println("POISON_ME=" + engine.getEventCount("POISON_ME")
                + " BORN_AFTER=" + engine.getEventCount("BORN_AFTER")
                + " GOOD_SUB=" + engine.getEventCount("GOOD_SUB"));
    }


    @Test
    public void aRejectedAdjustKeepsTheOldSubscriptionAlive() throws Exception {
        engine.registerStream("ADJ_IN", SCHEMA);
        engine.subscribe("ADJ_SUB", "SELECT * FROM " + MATCH + " WHERE b > 0", URL);
        push("ADJ_IN", 1, 1_000L);
        long before = engine.getEventCount("ADJ_SUB");
        Assert.assertTrue("the subscription must work to begin with", before > 0);

        try {
            engine.adjustTag("ADJ_SUB", UNBUILDABLE);
            Assert.fail("the unbuildable query must be rejected");
        } catch (Exception expected) {
            System.out.println("adjust rejected as expected: " + expected.getMessage());
        }

        Assert.assertTrue("the old subscription must survive a rejected adjust",
                jepcEngine.getQueries().containsKey("ADJ_SUB"));
        Assert.assertEquals("and must keep its original query",
                "SELECT * FROM " + MATCH + " WHERE b > 0",
                jepcEngine.getQueries().get("ADJ_SUB"));

        push("ADJ_IN", 2, 2_000L);
        long after = engine.getEventCount("ADJ_SUB");
        System.out.println("ADJ_SUB results " + before + " -> " + after);
        Assert.assertTrue("the surviving subscription must still produce", after > before);
        Assert.assertEquals("writes must survive a rejected adjust", 2, engine.getEventCount("ADJ_IN"));
    }


    @Test
    public void anUnbuildableStoredQueryDoesNotPoisonStartup() throws Exception {
        engine.registerStream("BOOT_IN", SCHEMA);
        engine.subscribe("BOOT_SUB", "SELECT * FROM " + MATCH + " WHERE b > 0", URL);
        push("BOOT_IN", 1, 1_000L);

        engine.pushEvent(QueueBasedTransactionalEngine.CONSUMER_QUERY_STREAM,
                new SimpleEvent(new Object[]{"ROTTEN_SUB", UNBUILDABLE, "CREATE", URL}, 5_000L));
        engine.awaitApplied();

        engine.close();
        chronicleEngine = new ChronicleEngine(ROOT.resolve("chronicle"));
        jepcEngine = new JEPCEngine(ROOT.resolve("jepc"));
        engine = new QueueBasedTransactionalEngine(
                ROOT.resolve("tx").toString(), chronicleEngine, jepcEngine);

        Assert.assertFalse("the unbuildable stored query must not be restored",
                jepcEngine.getQueries().containsKey("ROTTEN_SUB"));
        Assert.assertTrue("the healthy stored subscription must be restored",
                jepcEngine.getQueries().containsKey("BOOT_SUB"));

        push("BOOT_IN", 2, 6_000L);
        System.out.println("after restart: BOOT_IN=" + engine.getEventCount("BOOT_IN")
                + " BOOT_SUB=" + engine.getEventCount("BOOT_SUB"));
        Assert.assertEquals("the schema must be writable after a rotten query was skipped",
                2, engine.getEventCount("BOOT_IN"));
        Assert.assertTrue("the restored subscription must still produce",
                engine.getEventCount("BOOT_SUB") > 0);
    }
}

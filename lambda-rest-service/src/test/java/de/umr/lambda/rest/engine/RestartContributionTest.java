package de.umr.lambda.rest.engine;

import de.umr.chronicledb.common.query.cursor.Cursor;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;


public class RestartContributionTest {

    private static final Path ROOT = Paths.get("./testDirRestartContribution");
    private static final EventSchema SCHEMA = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER));
    private static final String URL = "http://localhost:1/unused/";

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private QueueBasedTransactionalEngine engine;
    private boolean closedByTest;

    @Before
    public void setup() throws Exception {
        IOUtil.deleteDirectoryRecursively(ROOT);
        open();
    }

    @After
    public void teardown() throws Exception {
        if (!closedByTest)
            engine.close();
        IOUtil.deleteDirectoryRecursively(ROOT);
    }

    private void open() throws IOException, EPException {
        chronicleEngine = new ChronicleEngine(ROOT.resolve("chronicle"));
        jepcEngine = new JEPCEngine(ROOT.resolve("jepc"));
        engine = new QueueBasedTransactionalEngine(
                ROOT.resolve("transaction").toString(), chronicleEngine, jepcEngine);
        closedByTest = false;
    }

    private void restart() throws Exception {
        engine.close();
        closedByTest = true;
        open();
    }

    private Set<String> contributors(String tag) {
        return new HashSet<>(jepcEngine.getContributingStreamsForTag(tag.toUpperCase()));
    }

    private List<Event> stored(String stream) throws IOException {
        List<Event> events = new ArrayList<>();
        try (Cursor<Event> cursor = chronicleEngine.queryStreamInRange(
                stream.toUpperCase(), Long.MIN_VALUE, Long.MAX_VALUE)) {
            cursor.open();
            while (cursor.hasNext())
                events.add(cursor.next());
        }
        return events;
    }

    private void push(String stream, int value, long time) throws Exception {
        engine.pushEvent(stream.toUpperCase(), new SimpleEvent(new Object[]{value}, time));
        engine.awaitApplied();
    }

    @Test
    public void onlyInputStreamsFeedSubscriptionsAfterARestart() throws Exception {
        engine.registerStream("IN_A", SCHEMA);
        engine.registerStream("IN_B", SCHEMA);
        engine.subscribe("Q_ONE", "SELECT * FROM MATCH(reading:INTEGER)", URL);

        Set<String> before = contributors("Q_ONE");
        push("IN_A", 1, 1L);
        Assert.assertEquals("the subscription must produce a result before the restart",
                1, stored("Q_ONE").size());

        restart();

        Set<String> after = contributors("Q_ONE");
        System.out.println("CONTRIB before=" + before + " after=" + after);

        Assert.assertEquals("only the input streams may feed the subscription",
                new HashSet<>(java.util.Arrays.asList("IN_A", "IN_B")), after);
        Assert.assertEquals("the contributor set must be unchanged by a restart", before, after);
        Assert.assertFalse("a subscription must never consume its own result stream",
                after.contains("Q_ONE"));

        // And it still works: a new event must still reach the restored subscription.
        push("IN_B", 2, 2L);
        Assert.assertEquals("the restored subscription must keep producing",
                2, stored("Q_ONE").size());
    }

    @Test
    public void aSubscriptionAddedAfterARestartDoesNotConsumeExistingResults() throws Exception {
        engine.registerStream("SRC", SCHEMA);
        engine.subscribe("Q_FIRST", "SELECT * FROM MATCH(reading:INTEGER)", URL);
        push("SRC", 5, 1L);
        Assert.assertEquals(1, stored("Q_FIRST").size());

        restart();

        engine.subscribe("Q_SECOND", "SELECT * FROM MATCH(reading:INTEGER)", URL);
        Set<String> second = contributors("Q_SECOND");
        System.out.println("CONTRIB second=" + second);

        Assert.assertTrue("the new subscription must read the input stream", second.contains("SRC"));
        Assert.assertFalse("it must not read the older subscription's result stream",
                second.contains("Q_FIRST"));

        push("SRC", 6, 2L);
        Assert.assertEquals("the older subscription keeps working", 2, stored("Q_FIRST").size());
        Assert.assertEquals("the new one produces exactly one result for one input",
                1, stored("Q_SECOND").size());
    }

    @Test
    public void contributeRecordsStillResolveAfterARestart() throws Exception {
        engine.registerStream("AUD_SRC", SCHEMA);
        engine.subscribe("Q_AUD", "SELECT * FROM MATCH(reading:INTEGER) WHERE reading > 10", URL);
        push("AUD_SRC", 42, 1L);
        long resultTime = stored("Q_AUD").get(0).getStartingSystemTime();

        restart();

        var response = engine.verify("Q_AUD", resultTime);
        int seen = 0;
        for (var entry : response.getEntries()) {
            Assert.assertNotEquals("verify must not name a result stream as a source",
                    "Q_AUD", entry.getStreamName());
            for (Event contributing : entry.getEvents()) {
                Assert.assertEquals(42, ((Number) contributing.get(0)).intValue());
                seen++;
            }
        }
        Assert.assertEquals("the contributing event must still be found after a restart", 1, seen);
    }
}

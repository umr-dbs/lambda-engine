package de.umr.lambda.rest.engine;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import org.junit.*;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


@Ignore
public class ScaledRestartTest {

    private static final Path ROOT = Paths.get("./testDirScaledRestart");
    private static final String URL = "http://localhost:1/unused/";

    private static final int FAMILIES = 10;
    private static final int STREAMS_PER_FAMILY = 20;      // 200 plain streams
    private static final int CLUSTER_MEMBERS = 20;         // + one clustered index
    private static final int SUBS_PER_FAMILY = 3;          // 30 subscriptions
    private static final int EVENTS_PER_STREAM = 10;

    private ChronicleEngine chronicleEngine;
    private JEPCEngine jepcEngine;
    private QueueBasedTransactionalEngine engine;

    @Before
    public void setup() throws Exception {
        IOUtil.deleteDirectoryRecursively(ROOT);
        open();
    }

    private void open() throws Exception {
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
        }
        IOUtil.deleteDirectoryRecursively(ROOT);
    }

    private static EventSchema schemaOf(int fam) {
        return new EventSchema(
                new Attribute("k" + fam, Attribute.DataType.INTEGER),
                new Attribute("v" + fam, Attribute.DataType.INTEGER),
                new Attribute("w" + fam, Attribute.DataType.LONG));
    }

    private static String matchOf(int fam) {
        return String.format("MATCH(k%d:INTEGER, v%d:INTEGER, w%d:LONG)", fam, fam, fam);
    }

    private static String streamName(int fam, int i) {
        return String.format("SR_F%02d_S%03d", fam, i);
    }

    private static String tagOf(int fam, int s) {
        return String.format("SRSUB_F%02d_%d", fam, s);
    }

    private static int value(int i, int j) {
        return (j * 137 + i * 7) % 1000;
    }

    private static int threshold(int s) {
        return 960 + s * 10;        // 960, 970, 980
    }

    private void pushRound(long baseTime) throws Exception {
        for (int fam = 0; fam < FAMILIES; fam++)
            for (int i = 0; i < STREAMS_PER_FAMILY; i++)
                for (int j = 0; j < EVENTS_PER_STREAM; j++)
                    engine.pushEvent(streamName(fam, i), new SimpleEvent(
                            new Object[]{i, value(i, j), 1000L + j},
                            baseTime + j * 1000L + i));
        for (int m = 0; m < CLUSTER_MEMBERS; m++)
            for (int j = 0; j < EVENTS_PER_STREAM; j++)
                engine.pushEvent("SR_CL_" + m, new SimpleEvent(
                        new Object[]{m, value(m, j), 2000L + j},
                        baseTime + j * 1000L + m));
        engine.awaitApplied();
    }

    @Test
    public void manyStreamsAndSubscriptionsSurviveACleanClose() throws Exception {
        for (int fam = 0; fam < FAMILIES; fam++)
            for (int i = 0; i < STREAMS_PER_FAMILY; i++)
                engine.registerStream(streamName(fam, i), schemaOf(fam));

        List<String> members = new ArrayList<>();
        for (int m = 0; m < CLUSTER_MEMBERS; m++)
            members.add("SR_CL_" + m);
        engine.registerClusteredIndex("SR_CLUSTER", members, schemaOf(0));

        int subs = 0;
        for (int fam = 0; fam < FAMILIES; fam++)
            for (int s = 0; s < SUBS_PER_FAMILY; s++) {
                engine.subscribe(tagOf(fam, s),
                        String.format("SELECT * FROM %s WHERE v%d > %d",
                                matchOf(fam), fam, threshold(s)), URL);
                subs++;
            }

        pushRound(1_000_000L);

        // ---------------------------------------------------------------- snapshot
        List<String> streamsBefore = new ArrayList<>(chronicleEngine.getStreamNames());
        java.util.Collections.sort(streamsBefore);
        Map<String, Long> countsBefore = new LinkedHashMap<>();
        for (String name : streamsBefore)
            countsBefore.put(name, engine.getEventCount(name));
        Map<String, String> queriesBefore = new LinkedHashMap<>(jepcEngine.getQueries());

        long resultsBefore = 0;
        for (int fam = 0; fam < FAMILIES; fam++)
            for (int s = 0; s < SUBS_PER_FAMILY; s++)
                resultsBefore += engine.getEventCount(tagOf(fam, s));

        System.out.println("BEFORE  streams=" + streamsBefore.size()
                + " subscriptions=" + queriesBefore.size()
                + " results=" + resultsBefore);
        Assert.assertEquals("every subscription must be registered", subs, queriesBefore.size());
        Assert.assertTrue("the subscriptions must have produced something", resultsBefore > 0);

        engine.close();
        open();

        List<String> streamsAfter = new ArrayList<>(chronicleEngine.getStreamNames());
        java.util.Collections.sort(streamsAfter);
        Assert.assertEquals("the stream list must come back unchanged", streamsBefore, streamsAfter);

        List<String> countMismatches = new ArrayList<>();
        for (String name : streamsBefore) {
            long after = engine.getEventCount(name);
            if (after != countsBefore.get(name))
                countMismatches.add(name + " " + countsBefore.get(name) + "->" + after);
        }
        System.out.println("AFTER   streams=" + streamsAfter.size()
                + " subscriptions=" + jepcEngine.getQueries().size()
                + " countMismatches=" + countMismatches.size()
                + (countMismatches.isEmpty() ? "" : " " + countMismatches.subList(0,
                        Math.min(5, countMismatches.size()))));
        Assert.assertEquals("no stream may lose events over a clean close",
                List.of(), countMismatches);

        Assert.assertEquals("every subscription must be restored",
                queriesBefore.keySet(), jepcEngine.getQueries().keySet());
        for (Map.Entry<String, String> q : queriesBefore.entrySet())
            Assert.assertEquals("the restored query text must match for " + q.getKey(),
                    q.getValue(), jepcEngine.getQueries().get(q.getKey()));


        for (int fam = 0; fam < FAMILIES; fam++)
            Assert.assertEquals("schema of " + streamName(fam, 0),
                    schemaOf(fam).toString(),
                    chronicleEngine.getSchema(streamName(fam, 0)).toString());

        pushRound(9_000_000L);

        long resultsAfter = 0;
        int fired = 0;
        for (int fam = 0; fam < FAMILIES; fam++)
            for (int s = 0; s < SUBS_PER_FAMILY; s++) {
                long n = engine.getEventCount(tagOf(fam, s));
                resultsAfter += n;
                if (n > countsBefore.getOrDefault(tagOf(fam, s), 0L))
                    fired++;
            }
        System.out.println("REFIRE  results " + resultsBefore + " -> " + resultsAfter
                + ", subscriptions that produced new results: " + fired + "/" + subs);

        Assert.assertEquals("every restored subscription must fire on new events", subs, fired);
        Assert.assertTrue("the second round must add results", resultsAfter > resultsBefore);
    }
}

package de.umr.lambda.rest.engine;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.Event;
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
import java.util.Arrays;
import java.util.List;


public class ClusteredIndexRestartTest {

    private static final Path ROOT = Paths.get("./testDirClusteredRestart");
    private static final EventSchema SCHEMA = new EventSchema(
            new Attribute("reading", Attribute.DataType.INTEGER));

    private static final String INDEX = "CIDX";
    private static final String FIRST = "CIDX_FIRST";
    private static final String SECOND = "CIDX_SECOND";
    private static final String PLAIN = "PLAIN_CONTROL";

    private ChronicleEngine engine;

    @Before
    public void setup() throws Exception {
        IOUtil.deleteDirectoryRecursively(ROOT);
        engine = new ChronicleEngine(ROOT);
    }

    @After
    public void teardown() throws Exception {
        try {
            engine.close();
        } catch (Exception ignored) {
        }
        IOUtil.deleteDirectoryRecursively(ROOT);
    }

    private int count(String stream) throws IOException {
        int n = 0;
        try (Cursor<Event> cursor = engine.queryStreamInRange(stream, Long.MIN_VALUE, Long.MAX_VALUE)) {
            cursor.open();
            while (cursor.hasNext()) {
                cursor.next();
                n++;
            }
        }
        return n;
    }


    private long systemTime = 1;

    private void push(String stream, int howMany, long startTime) throws IOException {
        for (int i = 0; i < howMany; i++)
            engine.pushEventWithSystemTime(stream, new SimpleEvent(new Object[]{i}, startTime + i),
                    systemTime++);
    }

    @Test
    public void clusteredMembersKeepTheirEventsAcrossARestart() throws Exception {
        engine.registerClusteredIndex(INDEX, Arrays.asList(FIRST, SECOND), SCHEMA);
        engine.registerStream(PLAIN, SCHEMA);

        push(FIRST, 5, 1000L);
        push(SECOND, 7, 2000L);
        push(PLAIN, 3, 3000L);

        int firstBefore = count(FIRST);
        int secondBefore = count(SECOND);
        int plainBefore = count(PLAIN);
        System.out.println("BEFORE  first=" + firstBefore + " second=" + secondBefore
                + " plain=" + plainBefore);
        Assert.assertEquals("the test itself must write to the first member", 5, firstBefore);
        Assert.assertEquals("the test itself must write to the second member", 7, secondBefore);
        Assert.assertEquals("the test itself must write to the plain stream", 3, plainBefore);

        engine.close();


        try (java.util.stream.Stream<Path> walk = java.nio.file.Files.walk(ROOT)) {
            walk.filter(java.nio.file.Files::isRegularFile).forEach(p -> {
                try {
                    System.out.println("ONDISK " + ROOT.relativize(p) + " = "
                            + java.nio.file.Files.size(p) + " bytes");
                } catch (IOException ignored) {
                }
            });
        }

        engine = new ChronicleEngine(ROOT);

        List<String> findings = new ArrayList<>();
        int firstAfter = count(FIRST);
        int secondAfter = count(SECOND);
        int plainAfter = count(PLAIN);
        System.out.println("AFTER   first=" + firstAfter + " second=" + secondAfter
                + " plain=" + plainAfter);

        if (plainAfter != plainBefore)
            findings.add("the plain stream lost data too, so this is not clustered-specific");
        if (firstAfter == firstBefore && secondAfter != secondBefore)
            findings.add("only members after the first lost data: load() calling initialize() is the cause");
        if (firstAfter != firstBefore && secondAfter != secondBefore)
            findings.add("the whole clustered index came back empty: flush or system-time visibility");
        if (firstAfter == firstBefore && secondAfter == secondBefore)
            findings.add("clustered data survived here, so the bug is in how contribute streams are registered");
        System.out.println("VERDICT " + findings);

        Assert.assertEquals("plain control must survive", plainBefore, plainAfter);
        Assert.assertEquals("first clustered member must survive", firstBefore, firstAfter);
        Assert.assertEquals("second clustered member must survive", secondBefore, secondAfter);
    }
}

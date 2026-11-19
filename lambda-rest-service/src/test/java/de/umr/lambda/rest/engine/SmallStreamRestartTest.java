package de.umr.lambda.rest.engine;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.Event;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.chronicledb.common.query.cursor.Cursor;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;


public class SmallStreamRestartTest {

    private static final Path ROOT = Paths.get("./testDirSmallStreamRestart");
    private static final EventSchema TINY =
            new EventSchema(new Attribute("a", Attribute.DataType.INTEGER));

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

    private void dump(String when, String stream) throws IOException {
        Path dir = ROOT.resolve("chronicle").resolve(stream);
        StringBuilder line = new StringBuilder("  " + when + " : ");
        if (Files.isDirectory(dir)) {
            List<Path> files = new ArrayList<>();
            try (var s = Files.list(dir)) {
                s.sorted().forEach(files::add);
            }
            for (Path p : files)
                line.append(p.getFileName()).append('=').append(Files.size(p)).append("B  ");
        } else {
            line.append("<no directory>");
        }
        System.out.println(line);
    }

    private List<Integer> scan(String stream) throws IOException {
        List<Integer> values = new ArrayList<>();
        try (Cursor<Event> cursor = chronicleEngine.queryStreamInRange(stream, 0L, Long.MAX_VALUE)) {
            cursor.open();
            while (cursor.hasNext())
                values.add(cursor.next().get(0, Integer.class));
        }
        return values;
    }

    @Test
    public void threeEventsSurviveACleanRestart() throws Exception {
        engine.registerStream("TINY", TINY);
        for (int i = 0; i < 3; i++)
            engine.pushEvent("TINY", new SimpleEvent(new Object[]{i}, 1_000L + i));
        engine.awaitApplied();

        long countBefore = engine.getEventCount("TINY");
        List<Integer> scanBefore = scan("TINY");
        System.out.println("BEFORE CLOSE  count=" + countBefore + " scan=" + scanBefore);
        dump("before close", "TINY");
        Assert.assertEquals("the engine must report what it accepted", 3, countBefore);

        engine.close();
        dump("after close ", "TINY");

        open();
        long countAfter = engine.getEventCount("TINY");
        List<Integer> scanAfter = scan("TINY");
        System.out.println("AFTER REOPEN  count=" + countAfter + " scan=" + scanAfter);

        Assert.assertEquals("the 3 events must still be readable", List.of(0, 1, 2), scanAfter);
        Assert.assertEquals("and the count must still be 3", 3, countAfter);
    }

    @Test
    public void aStringSchemaStreamSurvivesACleanRestart() throws Exception {
        EventSchema consumerLike = new EventSchema(
                new Attribute("TAG", Attribute.DataType.STRING),
                new Attribute("QUERY", Attribute.DataType.STRING),
                new Attribute("OPERATION", Attribute.DataType.STRING),
                new Attribute("URL", Attribute.DataType.STRING));
        engine.registerStream("CQ_LIKE", consumerLike);
        for (int i = 0; i < 3; i++)
            engine.pushEvent("CQ_LIKE", new SimpleEvent(
                    new Object[]{"TAG" + i, "SELECT * FROM MATCH(a:INTEGER)", "CREATE", "http://x/" + i},
                    2_000L + i));
        engine.awaitApplied();
        Assert.assertEquals(3, engine.getEventCount("CQ_LIKE"));

        engine.close();
        dump("after close ", "CQ_LIKE");
        open();

        long after = engine.getEventCount("CQ_LIKE");
        System.out.println("STRING SCHEMA  count after reopen=" + after);
        Assert.assertEquals("the 3 consumer-query rows must survive", 3, after);
    }

    @Test
    public void aRolledOverStreamKeepsItsTail() throws Exception {
        engine.registerStream("TAIL", TINY);
        int total = 20_000;
        for (int i = 0; i < total; i++)
            engine.pushEvent("TAIL", new SimpleEvent(new Object[]{i % 1000}, 10_000L + i));
        engine.awaitApplied();
        Assert.assertEquals(total, engine.getEventCount("TAIL"));

        engine.close();
        dump("after close ", "TAIL");
        open();

        long after = engine.getEventCount("TAIL");
        System.out.println("ROLLED+TAIL    pushed=" + total + " after reopen=" + after);
        Assert.assertEquals("no events may be lost from the unflushed tail", total, after);
    }

    @Test
    public void everyStreamIsFlushedNotJustTheFirst() throws Exception {
        for (int s = 0; s < 5; s++) {
            engine.registerStream("MULTI" + s, TINY);
            for (int i = 0; i < 3; i++)
                engine.pushEvent("MULTI" + s, new SimpleEvent(new Object[]{i}, 3_000L + s * 10L + i));
        }
        engine.awaitApplied();

        engine.close();
        open();

        StringBuilder counts = new StringBuilder();
        for (int s = 0; s < 5; s++)
            counts.append("MULTI").append(s).append('=').append(engine.getEventCount("MULTI" + s)).append(' ');
        System.out.println("MANY STREAMS   " + counts);
        for (int s = 0; s < 5; s++)
            Assert.assertEquals("MULTI" + s + " lost its events", 3, engine.getEventCount("MULTI" + s));
    }

    @Test
    public void aClusteredStreamSurvivesACleanRestart() throws Exception {
        engine.registerClusteredIndex("CIDX", List.of("CA", "CB"), TINY);
        for (int i = 0; i < 3; i++) {
            engine.pushEvent("CA", new SimpleEvent(new Object[]{i}, 4_000L + i));
            engine.pushEvent("CB", new SimpleEvent(new Object[]{i}, 4_100L + i));
        }
        engine.awaitApplied();
        Assert.assertEquals(3, engine.getEventCount("CA"));

        engine.close();
        dump("after close ", "CIDX");
        open();

        long ca = engine.getEventCount("CA");
        long cb = engine.getEventCount("CB");
        // Distinguishes "the page was lost" from "the page is there but the aggregate is wrong".
        List<Integer> scanA = scan("CA");
        System.out.println("CLUSTERED      CA=" + ca + " CB=" + cb + " scanCA=" + scanA);
        Assert.assertEquals("CA lost its events", 3, ca);
        Assert.assertEquals("CB lost its events", 3, cb);
    }
}

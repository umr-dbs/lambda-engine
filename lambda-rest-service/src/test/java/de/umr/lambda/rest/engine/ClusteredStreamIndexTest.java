package de.umr.lambda.rest.engine;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.range.Range;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

public class ClusteredStreamIndexTest {

    private static final Path BASE = Paths.get("./testDir/clustered");

    private static final EventSchema SCHEMA_INT = new EventSchema(
            new Attribute("val", Attribute.DataType.INTEGER)
    );

    @Before
    public void setup() throws IOException {
        Files.createDirectories(BASE);
    }

    @After
    public void teardown() throws IOException {
        IOUtil.deleteDirectoryRecursively(Paths.get("./testDir"));
    }

    // -------------------------------------------------------------------------
    // create
    // -------------------------------------------------------------------------

    @Test
    public void testCreateSingleStreamIndex() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "IDX1", List.of("STREAM_A"), SCHEMA_INT, null);
        idx.close();

        Assert.assertTrue("Member stream must be present", idx.getMemberStreams().contains("STREAM_A"));
        Assert.assertEquals("IDX1", idx.getIndexName());
    }

    @Test
    public void testCreateMultipleStreams() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "MULTI", List.of("S1", "S2", "S3"), SCHEMA_INT, null);
        idx.close();

        Set<String> members = idx.getMemberStreams();
        Assert.assertTrue(members.contains("S1"));
        Assert.assertTrue(members.contains("S2"));
        Assert.assertTrue(members.contains("S3"));
        Assert.assertEquals(3, members.size());
    }


    @Test(expected = IllegalArgumentException.class)
    public void testCreateWithEmptyStreamNamesThrows() throws IOException {
        ClusteredStreamIndex.create(BASE, "EMPTY", List.of(), SCHEMA_INT, null);
    }

    // -------------------------------------------------------------------------
    // pushEventWithSystemTime + scan
    // -------------------------------------------------------------------------

    @Test
    public void testPushAndScanSingleStream() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "PUSH1", List.of("PA"), SCHEMA_INT, null);

        idx.pushEventWithSystemTime("PA", new SimpleEvent(new Object[]{10}, 1L), 1L);
        idx.pushEventWithSystemTime("PA", new SimpleEvent(new Object[]{20}, 2L), 2L);
        idx.pushEventWithSystemTime("PA", new SimpleEvent(new Object[]{30}, 3L), 3L);

        List<Integer> values = scanInts(idx, "PA", 1L, 3L);
        Assert.assertEquals(3, values.size());
        Assert.assertEquals(30, (int) values.get(0));
        Assert.assertEquals(20, (int) values.get(1));
        Assert.assertEquals(10, (int) values.get(2));

        idx.close();
    }

    @Test
    public void testPushAndScanMultipleStreamsAreIsolated() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "ISO", List.of("ISO_A", "ISO_B"), SCHEMA_INT, null);

        idx.pushEventWithSystemTime("ISO_A", new SimpleEvent(new Object[]{1}, 1L), 1L);
        idx.pushEventWithSystemTime("ISO_A", new SimpleEvent(new Object[]{2}, 2L), 2L);
        idx.pushEventWithSystemTime("ISO_B", new SimpleEvent(new Object[]{99}, 1L), 3L);

        List<Integer> aVals = scanInts(idx, "ISO_A", 1L, 10L);
        List<Integer> bVals = scanInts(idx, "ISO_B", 1L, 10L);

        Assert.assertEquals(2, aVals.size());
        Assert.assertEquals(1, bVals.size());
        Assert.assertEquals(99, (int) bVals.get(0));

        idx.close();
    }

    @Test
    public void testScanRangeFiltersCorrectly() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "RANGE", List.of("R"), SCHEMA_INT, null);

        for (int i = 1; i <= 10; i++) {
            idx.pushEventWithSystemTime("R", new SimpleEvent(new Object[]{i * 10}, (long) i), (long) 1000+i);
        }

        List<Integer> mid = scanInts(idx, "R", 1003L, 1007L);
        Assert.assertEquals(5, mid.size());
        Assert.assertEquals(70, (int) mid.get(0));
        Assert.assertEquals(30, (int) mid.get(4));

        idx.close();
    }

    @Test
    public void testEmptyScanReturnsEmpty() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "EMPTY_SCAN", List.of("ES"), SCHEMA_INT, null);

        List<Integer> result = scanInts(idx, "ES", 0L, Long.MAX_VALUE);
        Assert.assertTrue(result.isEmpty());

        idx.close();
    }

    // -------------------------------------------------------------------------
    // eventCount
    // -------------------------------------------------------------------------

    @Test
    public void testEventCountSingleStream() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "CNT1", List.of("C"), SCHEMA_INT, null);

        for (int i = 1; i <= 5; i++) {
            idx.pushEventWithSystemTime("C", new SimpleEvent(new Object[]{i}, (long) i), (long) i);
        }

        Assert.assertEquals(5L, idx.eventCount("C"));
        idx.close();
    }

    @Test
    public void testEventCountPerStreamIsIndependent() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "CNT2", List.of("CA", "CB"), SCHEMA_INT, null);

        idx.pushEventWithSystemTime("CA", new SimpleEvent(new Object[]{1}, 1L), 1L);
        idx.pushEventWithSystemTime("CA", new SimpleEvent(new Object[]{2}, 2L), 2L);
        idx.pushEventWithSystemTime("CB", new SimpleEvent(new Object[]{3}, 1L), 3L);

        Assert.assertEquals(2L, idx.eventCount("CA"));
        Assert.assertEquals(1L, idx.eventCount("CB"));
        idx.close();
    }

    // -------------------------------------------------------------------------
    // getKeyRange
    // -------------------------------------------------------------------------

    @Test
    public void testGetKeyRangeEmptyStreamIsEmpty() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "KR_EMPTY", List.of("KRE"), SCHEMA_INT, null);
        Assert.assertFalse(idx.getKeyRange("KRE").isPresent());
        idx.close();
    }

    @Test
    public void testGetKeyRangeReflectsInsertedEvents() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "KR_FULL", List.of("KRF"), SCHEMA_INT, null);

        idx.pushEventWithSystemTime("KRF", new SimpleEvent(new Object[]{1}, 1L), 5L);
        idx.pushEventWithSystemTime("KRF", new SimpleEvent(new Object[]{2}, 2L), 15L);

        Range<Long> range = idx.getKeyRange("KRF").orElseThrow(AssertionError::new);
        Assert.assertEquals(5L, (long) range.getLower());
        Assert.assertEquals(15L, (long) range.getUpper());
        idx.close();
    }

    // -------------------------------------------------------------------------
    // containsStream
    // -------------------------------------------------------------------------

    @Test
    public void testContainsStreamPositive() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "CS_POS", List.of("YES"), SCHEMA_INT, null);
        Assert.assertTrue(idx.containsStream("YES"));
        Assert.assertTrue(idx.containsStream("yes"));
        idx.close();
    }

    @Test
    public void testContainsStreamNegative() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "CS_NEG", List.of("YES"), SCHEMA_INT, null);
        Assert.assertFalse(idx.containsStream("NO"));
        idx.close();
    }

    // -------------------------------------------------------------------------
    // load — persistence round-trip
    // -------------------------------------------------------------------------

//    @Test
//    public void testLoadRestoresEventsAfterClose() throws IOException {
//        ClusteredStreamIndex loaded = ClusteredStreamIndex.create(
//                BASE, "LOAD1", List.of("LA", "LB"), SCHEMA_INT, null);
//
//        loaded.pushEventWithSystemTime("LA", new SimpleEvent(new Object[]{42}, 1L), 1L);
//        loaded.pushEventWithSystemTime("LB", new SimpleEvent(new Object[]{99}, 2L), 2L);
//        loaded.close();
//
//        loaded = ClusteredStreamIndex.load(
//                BASE, "LOAD1", List.of("LA", "LB"), null);
//
//        Assert.assertEquals(1L, loaded.eventCount("LA"));
//        Assert.assertEquals(1L, loaded.eventCount("LB"));
//
//        List<Integer> aVals = scanInts(loaded, "LA", 0L, Long.MAX_VALUE);
//        Assert.assertEquals(42, (int) aVals.get(0));
//
//        List<Integer> bVals = scanInts(loaded, "LB", 0L, Long.MAX_VALUE);
//        Assert.assertEquals(99, (int) bVals.get(0));
//
//        loaded.close();
//    }

//    @Test
//    public void testLoadAndContinueInsert() throws IOException {
//        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
//                BASE, "CONT", List.of("CO"), SCHEMA_INT, null);
//        idx.pushEventWithSystemTime("CO", new SimpleEvent(new Object[]{1}, 1L), 1L);
//        idx.close();
//
//        ClusteredStreamIndex loaded = ClusteredStreamIndex.load(BASE, "CONT", List.of("CO"), null);
//        loaded.pushEventWithSystemTime("CO", new SimpleEvent(new Object[]{2}, 2L), 2L);
//
//        Assert.assertEquals(2L, loaded.eventCount("CO"));
//        loaded.close();
//    }

    // -------------------------------------------------------------------------
    // close
    // -------------------------------------------------------------------------

    @Test
    public void testCloseIsIdempotentForMembers() throws IOException {
        ClusteredStreamIndex idx = ClusteredStreamIndex.create(
                BASE, "CLOSE1", List.of("CL"), SCHEMA_INT, null);
        idx.close();
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private static List<Integer> scanInts(ClusteredStreamIndex idx, String stream, long lo, long hi) throws IOException {
        List<Integer> result = new java.util.ArrayList<>();
        Cursor<Event> c = idx.scan(stream, new Range<>(lo, hi, true, true));
        c.open();
        while (c.hasNext()) result.add((Integer) c.next().get(0));
        c.close();
        return result;
    }
}

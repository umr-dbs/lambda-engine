package de.umr.lambda.rest.engine;

import de.umr.event.Event;
import de.umr.event.impl.SystemTimeEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.atomic.IntConstant;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.logical.True;
import de.umr.expressions.definition.predicate.Less;
import de.umr.jepc.v2.api.bridge.EPACallback;
import de.umr.lambda.rest.engine.attentionindex.MultiStreamATree;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class MultiStreamATreeTest {

    private static final EventSchema SCHEMA_A1 = new EventSchema(
            new Attribute("a1", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_A1_A2 = new EventSchema(
            new Attribute("a1", Attribute.DataType.INTEGER),
            new Attribute("a2", Attribute.DataType.INTEGER)
    );
    private static final EventSchema SCHEMA_A2 = new EventSchema(
            new Attribute("a2", Attribute.DataType.INTEGER)
    );

    private MultiStreamATree tree;

    private static class Collector implements EPACallback {
        final List<Event> received = new ArrayList<>();
        @Override public void receive(Event event) { received.add(event); }
    }

    private static SystemTimeEvent evt(int value, long ts) {
        return new SystemTimeEvent(new Object[]{value}, ts, ts + 1, ts);
    }

    private static SystemTimeEvent evt2(int a1, int a2, long ts) {
        return new SystemTimeEvent(new Object[]{a1, a2}, ts, ts + 1, ts);
    }

    private Collector addTag(String tag, EventSchema schema){
        tree.registerATree(schema);
        tree.addExpression(tag, schema, new True());
        Collector col = new Collector();
        tree.addEPA(tag, col);
        return col;
    }

    private Collector addTagWithExpr(String tag, EventSchema schema, Expression expr)  {
        tree.registerATree(schema);
        tree.addExpression(tag, schema, expr);
        Collector col = new Collector();
        tree.addEPA(tag, col);
        return col;
    }

    private void wire(String streamName, EventSchema streamSchema, String tagName, EventSchema tagSchema) {
        int[] indices = new int[tagSchema.getNumAttributes()];
        for (int i = 0; i < tagSchema.getNumAttributes(); i++) {
            String needed = tagSchema.getAttribute(i).getName();
            for (int k = 0; k < streamSchema.getNumAttributes(); k++) {
                if (streamSchema.getAttribute(k).getName().equals(needed)) {
                    indices[i] = k;
                    break;
                }
            }
        }
        List<EventSchemaMatchMaker.PermuteAndProject> list = new ArrayList<>();
        list.add(new EventSchemaMatchMaker.PermuteAndProject(streamName.toUpperCase(), indices, tagSchema));
        tree.addPermuteAndProjects(list);
    }

    @Before
    public void setup() {
        tree = new MultiStreamATree();
    }

    @Test
    public void testRegisterATreeNewSchema() {
        Collector col = addTag("Q1", SCHEMA_A1);
        wire("S1", SCHEMA_A1, "Q1", SCHEMA_A1);

        tree.match("S1", evt(1, 1L));

        Assert.assertEquals(1, col.received.size());
    }

    @Test
    public void testRegisterATreeExistingSchemaReused() {
        Collector colA = addTag("QA", SCHEMA_A1);
        Collector colB = addTag("QB", SCHEMA_A1);
        wire("S1", SCHEMA_A1, "QA", SCHEMA_A1);
        wire("S1", SCHEMA_A1, "QB", SCHEMA_A1);

        tree.match("S1", evt(5, 1L));

        Assert.assertEquals(1, colA.received.size());
        Assert.assertEquals(1, colB.received.size());
    }

    @Test
    public void testForwardOrder() {
        wire("Forward", SCHEMA_A1, "FQ", SCHEMA_A1);
        Collector col = addTag("FQ", SCHEMA_A1);

        tree.match("Forward", evt(42, 1L));

        Assert.assertEquals(1, col.received.size());
        Assert.assertEquals(42, ((Number) col.received.get(0).get(0)).intValue());
    }

    @Test
    public void testReverseOrder() {
        Collector col = addTag("RQ", SCHEMA_A1);
        wire("Reverse", SCHEMA_A1, "RQ", SCHEMA_A1);

        tree.match("Reverse", evt(99, 1L));

        Assert.assertEquals(1, col.received.size());
        Assert.assertEquals(99, ((Number) col.received.get(0).get(0)).intValue());
    }

    @Test
    public void testMatchUnknownStreamRoutesNothing() {
        Collector col = addTag("UQ", SCHEMA_A1);

        tree.match("NEVER_WIRED", evt(1, 1L));

        Assert.assertEquals(0, col.received.size());
    }

    @Test
    public void testMatchTrueExpressionForwardsEvent() {
        Collector col = addTag("TQ", SCHEMA_A1);
        wire("S", SCHEMA_A1, "TQ", SCHEMA_A1);

        tree.match("S", evt(7, 1L));

        Assert.assertEquals(1, col.received.size());
    }

    @Test
    public void testMatchBlockingExpressionDoesNotForwardEvent() {
        Expression a1LessThanZero = new Less(new Variable("A1"), new IntConstant(0));
        Collector col = addTagWithExpr("BQ", SCHEMA_A1, a1LessThanZero);
        wire("BS", SCHEMA_A1, "BQ", SCHEMA_A1);

        tree.match("BS", evt(5, 1L));

        Assert.assertEquals(0, col.received.size());
    }

    @Test
    public void testMatchPassingExpressionForwardsEvent() {
        Expression a1LessThan100 = new Less(new Variable("A1"), new IntConstant(100));
        Collector col = addTagWithExpr("PQ", SCHEMA_A1, a1LessThan100);
        wire("PS", SCHEMA_A1, "PQ", SCHEMA_A1);

        tree.match("PS", evt(5, 1L));

        Assert.assertEquals(1, col.received.size());
    }

    @Test
    public void testMatchMultipleTagsAllReceive() {
        Collector c1 = addTag("MQ1", SCHEMA_A1);
        Collector c2 = addTag("MQ2", SCHEMA_A1);
        Collector c3 = addTag("MQ3", SCHEMA_A1);
        wire("M", SCHEMA_A1, "MQ1", SCHEMA_A1);
        wire("M", SCHEMA_A1, "MQ2", SCHEMA_A1);
        wire("M", SCHEMA_A1, "MQ3", SCHEMA_A1);

        for (int i = 1; i <= 5; i++) tree.match("M", evt(i, i));

        Assert.assertEquals(5, c1.received.size());
        Assert.assertEquals(5, c2.received.size());
        Assert.assertEquals(5, c3.received.size());
    }

    @Test
    public void testMatchProjectionFirstAttribute() {
        Collector col = addTag("PA1", SCHEMA_A1);
        wire("SS", SCHEMA_A1_A2, "PA1", SCHEMA_A1);

        tree.match("SS", evt2(7, 99, 1L));

        Assert.assertEquals(1, col.received.size());
        Assert.assertEquals(7, ((Number) col.received.get(0).get(0)).intValue());
    }

    @Test
    public void testMatchProjectionSecondAttribute() {
        Collector col = addTag("PA2", SCHEMA_A2);
        wire("SS2", SCHEMA_A1_A2, "PA2", SCHEMA_A2);

        tree.match("SS2", evt2(3, 55, 1L));

        Assert.assertEquals(1, col.received.size());
        Assert.assertEquals(55, ((Number) col.received.get(0).get(0)).intValue());
    }

    @Test
    public void testMatchTwoDifferentSchemasOnSupersetStream() {
        Collector colA1 = addTag("DPA1", SCHEMA_A1);
        Collector colA2 = addTag("DPA2", SCHEMA_A2);
        wire("SS3", SCHEMA_A1_A2, "DPA1", SCHEMA_A1);
        wire("SS3", SCHEMA_A1_A2, "DPA2", SCHEMA_A2);

        tree.match("SS3", evt2(11, 22, 1L));

        Assert.assertEquals(1, colA1.received.size());
        Assert.assertEquals(11, ((Number) colA1.received.get(0).get(0)).intValue());
        Assert.assertEquals(1, colA2.received.size());
        Assert.assertEquals(22, ((Number) colA2.received.get(0).get(0)).intValue());
    }

    @Test
    public void testRemoveStreamStopsRouting() {
        Collector col = addTag("RmQ", SCHEMA_A1);
        wire("RmS", SCHEMA_A1, "RmQ", SCHEMA_A1);

        tree.match("RmS", evt(1, 1L));
        Assert.assertEquals(1, col.received.size());

        tree.removeStream("RmS");
        tree.match("RmS", evt(2, 2L));

        Assert.assertEquals(1, col.received.size());
    }

    @Test
    public void testRemoveStreamDoesNotAffectOtherStreams() {
        Collector col = addTag("KpQ", SCHEMA_A1);
        wire("Keep",   SCHEMA_A1, "KpQ", SCHEMA_A1);
        wire("Remove", SCHEMA_A1, "KpQ", SCHEMA_A1);

        tree.removeStream("Remove");
        tree.match("Keep", evt(7, 1L));

        Assert.assertEquals(1, col.received.size());
    }

    @Test
    public void testRemoveTagStopsRouting() {
        Collector col = addTag("TgQ", SCHEMA_A1);
        wire("TgS", SCHEMA_A1, "TgQ", SCHEMA_A1);

        tree.match("TgS", evt(10, 1L));
        Assert.assertEquals(1, col.received.size());

        tree.removeTag("TgQ");
        tree.match("TgS", evt(20, 2L));

        Assert.assertEquals(1, col.received.size());
    }

    @Test
    public void testRemoveTagDoesNotAffectOtherTags() {
        Collector keep   = addTag("KeepTag",   SCHEMA_A1);
        Collector remove = addTag("RemoveTag", SCHEMA_A1);
        wire("Sh", SCHEMA_A1, "KeepTag",   SCHEMA_A1);
        wire("Sh", SCHEMA_A1, "RemoveTag", SCHEMA_A1);

        tree.removeTag("RemoveTag");
        tree.match("Sh", evt(5, 1L));

        Assert.assertEquals(1, keep.received.size());
        Assert.assertEquals(0, remove.received.size());
    }

    @Test
    public void testRemoveTagThenReregisterWorks() {
        Collector before = addTag("ReQ", SCHEMA_A1);
        wire("ReS", SCHEMA_A1, "ReQ", SCHEMA_A1);

        tree.match("ReS", evt(1, 1L));
        Assert.assertEquals(1, before.received.size());

        tree.removeTag("ReQ");

        Collector after = addTag("ReQ", SCHEMA_A1);
        tree.match("ReS", evt(2, 2L));

        Assert.assertEquals(1, after.received.size());
        Assert.assertEquals(2, ((Number) after.received.get(0).get(0)).intValue());
    }

    @Test
    public void testRemoveTagWithNoSchemaEntryDoesNotThrow() {
        tree.addEPA("Orphan", event -> {});
        tree.removeTag("Orphan");
    }
}

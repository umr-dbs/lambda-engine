package de.umr.lambda.ql.operators.windows;

import java.text.ParseException;

import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.WindowGrouping;
import de.umr.lambda.ql.util.SingletonSchemaProvider;

public class JumpingWindowTest {

    @Test
    public void timeWindowJumpExistsTest() throws ParseException {
        String query = "SELECT * FROM TestStream WHERE a1 > 100.0 WINDOW (TIME 5 SECONDS JUMP 1 SECOND)";
        EventSchema eventSchema = new EventSchema(
                new Attribute("a1", Attribute.DataType.DOUBLE),
                new Attribute("a2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, JumpingWindow.Type.TIME);
        Window window = ((WindowGrouping) logicalOperator).getWindow();
        assertSize(5000L, window.getSize());
        assertSize(1000L, window.getJumpSize());
    }

    @Test
    public void timeWindowJumpDoesNotExistsTest() throws ParseException {
        String query = "SELECT * FROM TestStream WINDOW (TIME 5 SECONDS)";
        EventSchema eventSchema = new EventSchema(
                new Attribute("a1", Attribute.DataType.DOUBLE),
                new Attribute("a2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, JumpingWindow.Type.TIME);
        Window window = ((WindowGrouping) logicalOperator).getWindow();
        assertSize(5000L, window.getSize());
        assertSize(1L, window.getJumpSize());
    }

    @Test
    public void countWindowJumpExistsTest() throws ParseException {
        String query = "SELECT * FROM TestStream WINDOW (COUNT 12 EVENTS JUMP 5 EVENTS)";
        EventSchema eventSchema = new EventSchema(
                new Attribute("a1", Attribute.DataType.DOUBLE),
                new Attribute("a2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, JumpingWindow.Type.COUNT);
        Window window = ((WindowGrouping) logicalOperator).getWindow();
        assertSize(12L, window.getSize());
        assertSize(5L, window.getJumpSize());
    }

    @Test
    public void countWindowJumpDoesNotExistsTest() throws ParseException {
        String query = "SELECT * FROM TestStream WINDOW (COUNT 12 EVENTS)";
        EventSchema eventSchema = new EventSchema(
                new Attribute("a1", Attribute.DataType.DOUBLE),
                new Attribute("a2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, JumpingWindow.Type.COUNT);
        Window window = ((WindowGrouping) logicalOperator).getWindow();
        assertSize(12L, window.getSize());
        assertSize(1L, window.getJumpSize());
    }

    private void assertType(LogicalOperator logicalOperator, JumpingWindow.Type expected){
        Assert.assertEquals(1, logicalOperator.getInputCount());
        Assert.assertTrue(logicalOperator instanceof WindowGrouping);
        WindowGrouping windowGrouping = (WindowGrouping) logicalOperator;
        Assert.assertTrue(windowGrouping.getWindow() instanceof JumpingWindow);
        JumpingWindow window = (JumpingWindow) windowGrouping.getWindow();
        Assert.assertEquals(expected, window.getType());
    }

    private void assertSize(long expected, long size){
        Assert.assertEquals(expected, size);
    }

}
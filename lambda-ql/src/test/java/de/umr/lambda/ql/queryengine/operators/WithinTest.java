package de.umr.lambda.ql.queryengine.operators;

import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.Within;
import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.util.SingletonSchemaProvider;
import java.text.ParseException;

public class WithinTest {

    @Test
    public void withinExistsTest() throws ParseException {
        String query = "SELECT * FROM TestStream WITHIN (5 MILLISECONDS, 10 MILLISECONDS)";
        EventSchema eventSchema = new EventSchema(
                new Attribute("a1", Attribute.DataType.DOUBLE),
                new Attribute("a2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, Within.class);
        Within within = (Within) logicalOperator;
        assertSize(5, within.getStart());
        assertSize(10, within.getEnd());
    }

    private void assertSize(long expected, long size){
        Assert.assertEquals(expected, size);
    }

    private void assertType(LogicalOperator logicalOperator, Class<? extends LogicalOperator> clazz){
        Assert.assertEquals(1, logicalOperator.getInputCount());
        Assert.assertTrue( clazz.equals(logicalOperator.getClass()));
        Assert.assertTrue(logicalOperator.getInput(0) instanceof From);
    }
}
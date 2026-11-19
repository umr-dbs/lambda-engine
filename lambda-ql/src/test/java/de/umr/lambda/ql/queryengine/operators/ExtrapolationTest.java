/**
 * 
 */
package de.umr.lambda.ql.queryengine.operators;

import java.text.ParseException;
import java.util.Collections;

import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.logical.True;
import de.umr.expressions.definition.predicate.Greater;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.Extrapolation;
import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Extrapolation.AttributeExtrapolation;
import de.umr.lambda.ql.operators.Extrapolation.ExtrapolationType;
import de.umr.lambda.ql.util.SingletonSchemaProvider;

/**
 * @author koerberm
 *
 */
public class ExtrapolationTest {
	
	@Test
    public void testExtrapolationBasic() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream EXTRAPOLATE( 5 seconds FIELDS VALUE=LINEAR PARTITION BY ID)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, Extrapolation.class);
        Extrapolation ex = (Extrapolation) logicalOperator;
        
        Assert.assertEquals(5000L, ex.getDeltaT());
        Assert.assertEquals(false, ex.isDeduplicate());
        Assert.assertTrue(ex.getExtrapolationCondition() instanceof True);
        Assert.assertEquals(Collections.singletonList(new AttributeExtrapolation("VALUE", ExtrapolationType.LINEAR)), ex.getExtrapolations());
        Assert.assertEquals(Collections.singletonList("ID"), ex.getPartitionByAttributes());
    }
	
	@Test
    public void testExtrapolationDedupFalse() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream EXTRAPOLATE( 5 seconds DEDUP=false FIELDS VALUE=LINEAR PARTITION BY ID)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, Extrapolation.class);
        Extrapolation ex = (Extrapolation) logicalOperator;
        
        Assert.assertEquals(5000L, ex.getDeltaT());
        Assert.assertEquals(false, ex.isDeduplicate());
        Assert.assertTrue(ex.getExtrapolationCondition() instanceof True);
        Assert.assertEquals(Collections.singletonList(new AttributeExtrapolation("VALUE", ExtrapolationType.LINEAR)), ex.getExtrapolations());
        Assert.assertEquals(Collections.singletonList("ID"), ex.getPartitionByAttributes());
    }
	
	@Test
    public void testExtrapolationDedupTrue() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream EXTRAPOLATE( 5 seconds DEDUP=true FIELDS VALUE=LINEAR PARTITION BY ID)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, Extrapolation.class);
        Extrapolation ex = (Extrapolation) logicalOperator;
        
        Assert.assertEquals(5000L, ex.getDeltaT());
        Assert.assertEquals(true, ex.isDeduplicate());
        Assert.assertTrue(ex.getExtrapolationCondition() instanceof True);
        Assert.assertEquals(Collections.singletonList(new AttributeExtrapolation("VALUE", ExtrapolationType.LINEAR)), ex.getExtrapolations());
        Assert.assertEquals(Collections.singletonList("ID"), ex.getPartitionByAttributes());
    }
	
	@Test
    public void testExtrapolationCondition() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream EXTRAPOLATE( 5 seconds DEDUP=true IF ID > 10 FIELDS VALUE=LINEAR PARTITION BY ID)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, Extrapolation.class);
        Extrapolation ex = (Extrapolation) logicalOperator;
        
        Assert.assertEquals(5000L, ex.getDeltaT());
        Assert.assertEquals(true, ex.isDeduplicate());
        Assert.assertTrue(ex.getExtrapolationCondition() instanceof Greater);
        Assert.assertEquals(Collections.singletonList(new AttributeExtrapolation("VALUE", ExtrapolationType.LINEAR)), ex.getExtrapolations());
        Assert.assertEquals(Collections.singletonList("ID"), ex.getPartitionByAttributes());
    }
	
	
	private void assertType(LogicalOperator logicalOperator, Class<? extends LogicalOperator> clazz){
        Assert.assertEquals(1, logicalOperator.getInputCount());
        Assert.assertTrue( clazz.equals(logicalOperator.getClass()));
        Assert.assertTrue(logicalOperator.getInput(0) instanceof From);
    }

}

package de.umr.jepc.v2.ql.translators.operators;

import java.text.ParseException;

import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.atomic.PrevVariable;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Filter;
import de.umr.jepc.v2.ql.translators.SchemaProviderTestImplementation;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;

/**
 * 
 */
public class BooleanVariableTest {

	@Test
	public void testBooleanAttributeFilter() throws ParseException {
		EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.BOOLEAN)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream WHERE A1";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        Filter f = (Filter) compile;
        Assert.assertTrue(f.getCondition() instanceof Variable);
        
	}
	
	@Test
	public void testBooleanPrevAttributeFilter() throws ParseException {
		EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.BOOLEAN)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream WHERE PREV(A1)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        Filter f = (Filter) compile;
        Assert.assertTrue(f.getCondition() instanceof PrevVariable);
        
	}

}

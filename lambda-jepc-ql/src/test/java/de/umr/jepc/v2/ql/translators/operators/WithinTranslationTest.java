package de.umr.jepc.v2.ql.translators.operators;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.jepc.v2.addons.epa.Within;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Stream;
import de.umr.jepc.v2.ql.translators.SchemaProviderTestImplementation;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import org.junit.Assert;
import org.junit.Test;
import java.text.ParseException;

public class WithinTranslationTest {

	@Test
    public void testWithin() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream WITHIN(5 MILLISECONDS, 10 MILLISECONDS)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        
        assertType(compile, Within.class);
        Within wi = (Within) compile;

        Assert.assertEquals(5L, wi.getStart());
        Assert.assertEquals(10L, wi.getEnd());
    }
	
	private void assertType(EPA epa, Class<? extends EPA> clazz){
        Assert.assertEquals(1, epa.getInputEPAs().length);
        Assert.assertTrue( clazz.equals(epa.getClass()));
        Assert.assertTrue(epa.getInputEPAs()[0] instanceof Stream);
    }
}
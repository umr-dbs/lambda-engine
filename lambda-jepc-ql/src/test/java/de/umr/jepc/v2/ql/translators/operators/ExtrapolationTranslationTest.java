/**
 * 
 */
package de.umr.jepc.v2.ql.translators.operators;

import java.text.ParseException;
import java.util.Collections;

import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.jepc.v2.addons.epa.Extrapolation;
import de.umr.jepc.v2.addons.epa.Extrapolation.AttributeExtrapolation;
import de.umr.jepc.v2.addons.epa.Extrapolation.ExtrapolationType;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Stream;
import de.umr.jepc.v2.api.epa.pattern.Partition;
import de.umr.jepc.v2.ql.translators.SchemaProviderTestImplementation;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;

/**
 * @author koerberm
 *
 */
public class ExtrapolationTranslationTest {

	@Test
    public void testExtrapolationBasic() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream EXTRAPOLATE( 5 seconds FIELDS VALUE=LINEAR PARTITION BY ID)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        
        assertType(compile, Extrapolation.class);
        Extrapolation ex = (Extrapolation) compile;
        
        Assert.assertEquals(5000L, ex.getDeltaT());
        Assert.assertEquals(Collections.singletonList(new AttributeExtrapolation("VALUE", ExtrapolationType.LINEAR)), ex.getExtrapolationAttributes());
        Assert.assertEquals(new Partition("ID"), ex.getPartitionBy());
    }
	
	private void assertType(EPA epa, Class<? extends EPA> clazz){
        Assert.assertEquals(1, epa.getInputEPAs().length);
        Assert.assertTrue( clazz.equals(epa.getClass()));
        Assert.assertTrue(epa.getInputEPAs()[0] instanceof Stream);
    }
	
}

package de.umr.lambda.ql.queryengine.operators;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Resampler;
import de.umr.lambda.ql.util.SingletonSchemaProvider;
import org.junit.Assert;
import org.junit.Test;

import java.util.Collections;
import java.util.Optional;

public class ResamplingTest {

    @Test
    public void testResamplingBasic() {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream RESAMPLE( 5 seconds FIELDS VALUE=LINEAR )";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, Resampler.class);
        Resampler resampler = (Resampler) logicalOperator;

        Assert.assertEquals(5000L, resampler.getInterval());
        Assert.assertFalse(resampler.getReferenceTimestamp().isPresent());
        Assert.assertEquals(Collections.singletonList(new Resampler.FieldInterpolation("VALUE", Resampler.FieldInterpolation.InterpolationMethod.LINEAR)), resampler.getInterpolations());
    }

    @Test
    public void testResamplingWithReferenceTimestamp() {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream RESAMPLE( 5 seconds 1 second FIELDS VALUE=LINEAR )";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, Resampler.class);
        Resampler resampler = (Resampler) logicalOperator;

        Assert.assertEquals(5000L, resampler.getInterval());
        Assert.assertEquals(Optional.of(1000L), resampler.getReferenceTimestamp());
        Assert.assertEquals(Collections.singletonList(new Resampler.FieldInterpolation("VALUE", Resampler.FieldInterpolation.InterpolationMethod.LINEAR)), resampler.getInterpolations());
    }

    private void assertType(LogicalOperator logicalOperator, Class<? extends LogicalOperator> clazz){
        Assert.assertEquals(1, logicalOperator.getInputCount());
        Assert.assertTrue( clazz.equals(logicalOperator.getClass()));
        Assert.assertTrue(logicalOperator.getInput(0) instanceof From);
    }
}

package de.umr.jepc.v2.ql.translators.operators;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.jepc.v2.addons.epa.resampling.Resampler;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Stream;
import de.umr.jepc.v2.ql.translators.SchemaProviderTestImplementation;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import org.junit.Assert;
import org.junit.Test;

import java.util.List;
import java.util.Optional;

public class ResampleTranslationTest {

    @Test
    public void testResamplingBasic() {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream RESAMPLE( 5 seconds FIELDS VALUE=LINEAR, ID=LVCF )";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);

        assertType(compile, Resampler.class);
        Resampler resampler = (Resampler) compile;

        Assert.assertEquals(5000L, resampler.getInterval());
        Assert.assertFalse(resampler.getReferenceTimestamp().isPresent());
        Assert.assertEquals(List.of(new Resampler.FieldInterpolation("VALUE", Resampler.FieldInterpolation.InterpolationMethod.LINEAR), new Resampler.FieldInterpolation("ID", Resampler.FieldInterpolation.InterpolationMethod.LVCF)), resampler.getInterpolations());
    }

    @Test
    public void testResamplingWithReferenceTimestamp() {
        EventSchema eventSchema = new EventSchema(
                new Attribute("ID",    Attribute.DataType.LONG),
                new Attribute("VALUE", Attribute.DataType.DOUBLE)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream RESAMPLE( 5 seconds 1 second FIELDS VALUE=LINEAR, ID=LVCF )";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);

        assertType(compile, Resampler.class);
        Resampler resampler = (Resampler) compile;

        Assert.assertEquals(5000L, resampler.getInterval());
        Assert.assertEquals(Optional.of(1000L), resampler.getReferenceTimestamp());
        Assert.assertEquals(List.of(new Resampler.FieldInterpolation("VALUE", Resampler.FieldInterpolation.InterpolationMethod.LINEAR), new Resampler.FieldInterpolation("ID", Resampler.FieldInterpolation.InterpolationMethod.LVCF)), resampler.getInterpolations());
    }

    private void assertType(EPA epa, Class<? extends EPA> clazz){
        Assert.assertEquals(1, epa.getInputEPAs().length);
        Assert.assertEquals(clazz, epa.getClass());
        Assert.assertTrue(epa.getInputEPAs()[0] instanceof Stream);
    }
}

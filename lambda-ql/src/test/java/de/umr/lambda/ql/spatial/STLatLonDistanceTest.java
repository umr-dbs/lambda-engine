/**
 * 
 */
package de.umr.lambda.ql.spatial;

import java.text.ParseException;

import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.compound.spatial.numeric.SpatialLatLonDistance;
import de.umr.expressions.definition.predicate.Less;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Selection;
import de.umr.lambda.ql.util.SingletonSchemaProvider;

/**
 * @author mika
 *
 */
public class STLatLonDistanceTest {

	@Test
    public void testLonLatPointConversion() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("POINT", Attribute.DataType.GEOMETRY)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream WHERE ST_LATLONDISTANCE(point, POINT(1 1)) < 2.0";// < 10.0";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);

        Assert.assertEquals(Selection.class, logicalOperator.getClass());
        
        Selection s = (Selection) logicalOperator;
        Expression be = s.getExpression();
        
        Assert.assertEquals(Less.class, be.getClass());
        
        Less p = (Less) be;
        
        Assert.assertEquals(SpatialLatLonDistance.class,p.getInput(0).getClass());
	}        

}

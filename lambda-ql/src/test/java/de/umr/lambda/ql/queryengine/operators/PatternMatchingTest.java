package de.umr.lambda.ql.queryengine.operators;

import java.text.ParseException;
import java.util.List;

import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.atomic.ByteConstant;
import de.umr.expressions.definition.atomic.DoubleConstant;
import de.umr.expressions.definition.atomic.PrevVariable;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.logical.True;
import de.umr.expressions.definition.predicate.Equal;
import de.umr.expressions.definition.predicate.Greater;
import de.umr.expressions.definition.predicate.Less;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.PatternMatching;
import de.umr.lambda.ql.operators.pattern.MeasureAttribute;
import de.umr.lambda.ql.operators.pattern.Symbol;
import de.umr.lambda.ql.operators.pattern.regex.Atom;
import de.umr.lambda.ql.operators.pattern.regex.KleeneStar;
import de.umr.lambda.ql.operators.pattern.regex.Pattern;
import de.umr.lambda.ql.operators.pattern.regex.Sequence;
import de.umr.lambda.ql.util.SingletonSchemaProvider;

public class PatternMatchingTest {

    @Test
    public void testPatternMatchingBasic() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X Y " +
                "DEFINE X AS TRUE, Y AS A1=1.0 " +
                "WITHIN 5 SECONDS)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, PatternMatching.class);
        PatternMatching patternMatching = (PatternMatching) logicalOperator;
        
        long expWithin = 5000L;
        
        List<Symbol> expSymbols = List.of(
        		new Symbol('X', new True()),
                new Symbol('Y', new Equal(new Variable("A1"), new DoubleConstant(1.0)))
		);
        
        Pattern expPattern = new Sequence( new Atom('X'), new Atom('Y') );
        
        List<MeasureAttribute> expMeasureAttributes = List.of(
        		new MeasureAttribute("X", "A1", "R1")
		);
        
        List<String> expPartitionBy = List.of();

        Assert.assertEquals(expWithin, patternMatching.getWithin());
        Assert.assertEquals(expSymbols, patternMatching.getSymbols());
        Assert.assertEquals(expPattern, patternMatching.getPattern());
        Assert.assertEquals(expMeasureAttributes, patternMatching.getAttributes());
        Assert.assertEquals(expPartitionBy, patternMatching.getPartitionByAttributes());
    }

    @Test
    public void testPatternMatchingKleeneStar() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1, LAST(Y.A2) AS R2 " +
                "PATTERN X Y* Z " +
                "DEFINE X AS TRUE, Y AS A1=5.0, Z AS TRUE " +
                "WITHIN 5 SECONDS)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, PatternMatching.class);
        PatternMatching patternMatching = (PatternMatching) logicalOperator;
        
        long expWithin = 5000L;
        
        List<Symbol> expSymbols = List.of(
        		new Symbol('X', new True()),
        		new Symbol('Y', new Equal(new Variable("A1"), new DoubleConstant(5.0))),
        		new Symbol('Z', new True())
		);
        
        Pattern expPattern = new Sequence( new Atom('X'), new KleeneStar(new Atom('Y')), new Atom('Z') );
        
        List<MeasureAttribute> expMeasureAttributes = List.of(
        		new MeasureAttribute("X", "A1", "R1"),
        		new MeasureAttribute("Y", "A2", "R2", MeasureAttribute.MeasureFunction.LAST)
		);
        
        List<String> expPartitionBy = List.of();

        Assert.assertEquals(expWithin, patternMatching.getWithin());
        Assert.assertEquals(expSymbols, patternMatching.getSymbols());
        Assert.assertEquals(expPattern, patternMatching.getPattern());
        Assert.assertEquals(expMeasureAttributes, patternMatching.getAttributes());
        Assert.assertEquals(expPartitionBy, patternMatching.getPartitionByAttributes());
    }

    @Test
    public void testPatternMatchingNoWindow() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X " +
                "DEFINE X AS TRUE " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, PatternMatching.class);
        PatternMatching patternMatching = (PatternMatching) logicalOperator;
        
        
        long expWithin = Long.MAX_VALUE;
        
        List<Symbol> expSymbols = List.of(
        		new Symbol('X', new True())
		);
        
        Pattern expPattern = new Atom('X');
        
        List<MeasureAttribute> expMeasureAttributes = List.of(
        		new MeasureAttribute("X", "A1", "R1")
		);
        
        List<String> expPartitionBy = List.of();

        Assert.assertEquals(expWithin, patternMatching.getWithin());
        Assert.assertEquals(expSymbols, patternMatching.getSymbols());
        Assert.assertEquals(expPattern, patternMatching.getPattern());
        Assert.assertEquals(expMeasureAttributes, patternMatching.getAttributes());
        Assert.assertEquals(expPartitionBy, patternMatching.getPartitionByAttributes());
    }

    @Test
    public void testPatternMatchingPartitionBy() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X Y " +
                "DEFINE X AS TRUE, Y AS A1=1.0 " +
                "PARTITION BY A2 " +
                "WITHIN 5 SECONDS " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, PatternMatching.class);
        PatternMatching patternMatching = (PatternMatching) logicalOperator;
        
        long expWithin = 5000L;
        
        List<Symbol> expSymbols = List.of(
        		new Symbol('X', new True()),
                new Symbol('Y', new Equal(new Variable("A1"), new DoubleConstant(1.0)))
		);
        
        Pattern expPattern = new Sequence( new Atom('X'), new Atom('Y') );
        
        List<MeasureAttribute> expMeasureAttributes = List.of(
        		new MeasureAttribute("X", "A1", "R1")
		);
        
        List<String> expPartitionBy = List.of("A2");

        Assert.assertEquals(expWithin, patternMatching.getWithin());
        Assert.assertEquals(expSymbols, patternMatching.getSymbols());
        Assert.assertEquals(expPattern, patternMatching.getPattern());
        Assert.assertEquals(expMeasureAttributes, patternMatching.getAttributes());
        Assert.assertEquals(expPartitionBy, patternMatching.getPartitionByAttributes());
    }

    @Test
    public void testPatternMatchingTwoPartitionBy() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.INTEGER)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X Y " +
                "DEFINE X AS TRUE, Y AS A1=1.0 " +
                "PARTITION BY A2, A3 " +
                "WITHIN 5 SECONDS " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, PatternMatching.class);
        PatternMatching patternMatching = (PatternMatching) logicalOperator;
        
        long expWithin = 5000L;
        
        List<Symbol> expSymbols = List.of(
        		new Symbol('X', new True()),
                new Symbol('Y', new Equal(new Variable("A1"), new DoubleConstant(1.0)))
		);
        
        Pattern expPattern = new Sequence( new Atom('X'), new Atom('Y') );
        
        List<MeasureAttribute> expMeasureAttributes = List.of(
        		new MeasureAttribute("X", "A1", "R1")
		);
        
        List<String> expPartitionBy = List.of("A2", "A3");

        Assert.assertEquals(expWithin, patternMatching.getWithin());
        Assert.assertEquals(expSymbols, patternMatching.getSymbols());
        Assert.assertEquals(expPattern, patternMatching.getPattern());
        Assert.assertEquals(expMeasureAttributes, patternMatching.getAttributes());
        Assert.assertEquals(expPartitionBy, patternMatching.getPartitionByAttributes());
    }

    @Test
    public void testPatternMatchingPrev() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.INTEGER)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1, LAST(Y.A1) AS R2, Z.A1 AS R3 " +
                "PATTERN X Y* Z " +
                "DEFINE X AS TRUE, Y AS PREV(A1) < A1, Z AS A1 > 100 " +
                "WITHIN 5 SECONDS " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, PatternMatching.class);
        PatternMatching patternMatching = (PatternMatching) logicalOperator;
        
        long expWithin = 5000L;
        
        List<Symbol> expSymbols = List.of(
        		new Symbol('X', new True()),
        		new Symbol('Y', new Less(new PrevVariable("A1"), new Variable("A1"))),
        		new Symbol('Z', new Greater(new Variable("A1"),new ByteConstant(100)))
		);
        
        Pattern expPattern = new Sequence( new Atom('X'), new KleeneStar(new Atom('Y')), new Atom('Z') );
        
        List<MeasureAttribute> expMeasureAttributes = List.of(
        		new MeasureAttribute("X", "A1", "R1"),
        		new MeasureAttribute("Y", "A1", "R2", MeasureAttribute.MeasureFunction.LAST),
        		new MeasureAttribute("Z", "A1", "R3")
		);
        
        List<String> expPartitionBy = List.of();

        Assert.assertEquals(expWithin, patternMatching.getWithin());
        Assert.assertEquals(expSymbols, patternMatching.getSymbols());
        Assert.assertEquals(expPattern, patternMatching.getPattern());
        Assert.assertEquals(expMeasureAttributes, patternMatching.getAttributes());
        Assert.assertEquals(expPartitionBy, patternMatching.getPartitionByAttributes());
    }
    

    @Test
    public void testPatternMatchingPrevWithOffset() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.INTEGER)
        );
        SchemaProvider schemaProvider = new SingletonSchemaProvider("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1, LAST(Y.A1) AS R2, Z.A1 AS R3 " +
                "PATTERN X Y* Z " +
                "DEFINE X AS TRUE, Y AS PREV(A1, 5) < A1, Z AS A1 > 100 " +
                "WITHIN 5 SECONDS " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        assertType(logicalOperator, PatternMatching.class);
        PatternMatching patternMatching = (PatternMatching) logicalOperator;
        
        long expWithin = 5000L;
        
        List<Symbol> expSymbols = List.of(
        		new Symbol('X', new True()),
        		new Symbol('Y', new Less(new PrevVariable("A1",5), new Variable("A1"))),
        		new Symbol('Z', new Greater(new Variable("A1"),new ByteConstant(100)))
		);
        
        Pattern expPattern = new Sequence( new Atom('X'), new KleeneStar(new Atom('Y')), new Atom('Z') );
        
        List<MeasureAttribute> expMeasureAttributes = List.of(
        		new MeasureAttribute("X", "A1", "R1"),
        		new MeasureAttribute("Y", "A1", "R2", MeasureAttribute.MeasureFunction.LAST),
        		new MeasureAttribute("Z", "A1", "R3")
		);
        
        List<String> expPartitionBy = List.of();

        Assert.assertEquals(expWithin, patternMatching.getWithin());
        Assert.assertEquals(expSymbols, patternMatching.getSymbols());
        Assert.assertEquals(expPattern, patternMatching.getPattern());
        Assert.assertEquals(expMeasureAttributes, patternMatching.getAttributes());
        Assert.assertEquals(expPartitionBy, patternMatching.getPartitionByAttributes());
    }
    


    private void assertType(LogicalOperator logicalOperator, Class<? extends LogicalOperator> clazz){
        Assert.assertEquals(1, logicalOperator.getInputCount());
        Assert.assertTrue( clazz.equals(logicalOperator.getClass()));
        Assert.assertTrue(logicalOperator.getInput(0) instanceof From);
    }
}
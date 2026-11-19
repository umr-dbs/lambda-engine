package de.umr.jepc.v2.ql.translators.operators;

import java.text.ParseException;

import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.atomic.ByteConstant;
import de.umr.expressions.definition.atomic.DoubleConstant;
import de.umr.expressions.definition.atomic.PrevVariable;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.bindings.Binding;
import de.umr.expressions.definition.bindings.Bindings;
import de.umr.expressions.definition.logical.True;
import de.umr.expressions.definition.predicate.Equal;
import de.umr.expressions.definition.predicate.Greater;
import de.umr.expressions.definition.predicate.Less;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.PatternMatcher;
import de.umr.jepc.v2.api.epa.Stream;
import de.umr.jepc.v2.api.epa.pattern.Output;
import de.umr.jepc.v2.api.epa.pattern.Partition;
import de.umr.jepc.v2.api.epa.pattern.regex.Atom;
import de.umr.jepc.v2.api.epa.pattern.regex.KleeneStar;
import de.umr.jepc.v2.api.epa.pattern.regex.Sequence;
import de.umr.jepc.v2.api.epa.pattern.symbol.Symbol;
import de.umr.jepc.v2.api.epa.pattern.symbol.Symbols;
import de.umr.jepc.v2.ql.translators.SchemaProviderTestImplementation;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;

public class PatternMatchingTranslationTest {

    @Test
    public void testPatternMatchingBasic() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X Y " +
                "DEFINE X AS TRUE, Y AS A1=1.0 " +
                "WITHIN 5 SECONDS)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                5000L,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1")))),
                        new Symbol('Y', new Equal(
                                new Variable("A1"),
                                new DoubleConstant(1.0)
                        ))
                ),
                new Sequence(
                        new Atom('X'),
                        new Atom('Y')
                ),
                new Output("R1")
            );
        Assert.assertEquals(expected, patternMatcher);
    }

    @Test
    public void testPatternMatchingKleeneStar() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1, LAST(Y.A2) AS R2 " +
                "PATTERN X Y* Z " +
                "DEFINE X AS TRUE, Y AS A1=5.0, Z AS TRUE " +
                "WITHIN 5 SECONDS)";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                5000L,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1")))),
                        new Symbol('Y', new Equal(
                                new Variable("A1"),
                                new DoubleConstant(5.0)
                        ), new Bindings(new Binding("R2", new Variable("A2"), Binding.BindingTime.INCREMENTAL))),
                        new Symbol('Z', new True())
                ),
                new Sequence(
                        new Atom('X'),
                        new KleeneStar(new Atom('Y')),
                        new Atom('Z')
                ),
                new Output("R1", "R2")
        );
        Assert.assertEquals(expected, patternMatcher);
    }

    @Test
    public void testPatternMatchingNoWindow() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X " +
                "DEFINE X AS TRUE " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                Long.MAX_VALUE,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1"))))
                ),
                new Atom('X'),
                new Output("R1")
        );
        Assert.assertEquals(expected, patternMatcher);
    }
    
    @Test
    public void testPatternMatchingPartitionBy() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.STRING)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X " +
                "DEFINE X AS TRUE " +
                "PARTITION BY A3 " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                Long.MAX_VALUE,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1"))))
                ),
                new Atom('X'),
                new Output("R1"),
                new Partition("A3")
        );
        Assert.assertEquals(expected, patternMatcher);
    }
    
    @Test
    public void testPatternMatchingPartitionBy2Attributes() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.STRING),
                new Attribute("A4", Attribute.DataType.LONG)
                
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X " +
                "DEFINE X AS TRUE " +
                "PARTITION BY A3, A4 " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                Long.MAX_VALUE,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1"))))
                ),
                new Atom('X'),
                new Output("R1"),
                new Partition("A3","A4")
        );
        Assert.assertEquals(expected, patternMatcher);
    }

    @Test
    public void testPatternMatchingWithPrev() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.STRING),
                new Attribute("A4", Attribute.DataType.LONG)

        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1 " +
                "PATTERN X " +
                "DEFINE X AS TRUE " +
                "PARTITION BY A3, A4 " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                Long.MAX_VALUE,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1"))))
                ),
                new Atom('X'),
                new Output("R1"),
                new Partition("A3","A4")
        );
        Assert.assertEquals(expected, patternMatcher);
    }

    @Test
    public void testPatternMatchingPrev() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.INTEGER)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1, LAST(Y.A1) AS R2, Z.A1 AS R3 " +
                "PATTERN X Y* Z " +
                "DEFINE X AS TRUE, Y AS PREV(A1) < A1, Z AS A1 > 100 " +
                "WITHIN 5 SECONDS " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                5000L,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1")))),
                        new Symbol('Y',
                                new Less(new PrevVariable("A1", 1), new Variable("A1")),
                                new Bindings(new Binding("R2", new Variable("A1"), Binding.BindingTime.INCREMENTAL))
                        ),
                        new Symbol('Z',
                                new Greater(new Variable("A1"), new ByteConstant(100)),
                                new Bindings(new Binding("R3", new Variable("A1")))
                        )
                ),
                new Sequence(
                        new Atom('X'),
                        new KleeneStar(new Atom('Y')),
                        new Atom('Z')
                ),
                new Output("R1", "R2", "R3")
        );
        Assert.assertEquals(expected, patternMatcher);
    }

    @Test
    public void testPatternMatchingPrevWithOffset() throws ParseException {
        EventSchema eventSchema = new EventSchema(
                new Attribute("A1", Attribute.DataType.DOUBLE),
                new Attribute("A2", Attribute.DataType.STRING),
                new Attribute("A3", Attribute.DataType.INTEGER)
        );
        SchemaProvider schemaProvider = SchemaProviderTestImplementation.singleton("TestStream", eventSchema);
        String query = "SELECT * FROM TestStream MATCH_RECOGNIZE (" +
                "MEASURES X.A1 AS R1, LAST(Y.A1) AS R2, Z.A1 AS R3 " +
                "PATTERN X Y* Z " +
                "DEFINE X AS TRUE, Y AS PREV(A1, 5) < A1, Z AS A1 > 100 " +
                "WITHIN 5 SECONDS " +
                ")";

        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, schemaProvider);
        QueryCompiler jepcCompiler = new QueryCompiler();
        EPA compile = jepcCompiler.compile(logicalOperator);
        PatternMatcher patternMatcher = (PatternMatcher) compile;
        PatternMatcher expected = new PatternMatcher(
                new Stream("TestStream"),
                5000L,
                new Symbols(
                        new Symbol('X', new True(), new Bindings(new Binding("R1", new Variable("A1")))),
                        new Symbol('Y',
                                new Less(new PrevVariable("A1", 5), new Variable("A1")),
                                new Bindings(new Binding("R2", new Variable("A1"), Binding.BindingTime.INCREMENTAL))
                        ),
                        new Symbol('Z',
                                new Greater(new Variable("A1"), new ByteConstant(100)),
                                new Bindings(new Binding("R3", new Variable("A1")))
                        )
                ),
                new Sequence(
                        new Atom('X'),
                        new KleeneStar(new Atom('Y')),
                        new Atom('Z')
                ),
                new Output("R1", "R2", "R3")
        );
        Assert.assertEquals(expected, patternMatcher);
    }
    
    
    

    
    

}
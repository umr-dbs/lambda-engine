package de.umr.lambda.ql.queryengine.lang.visitor.expressions;

import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.TokenStream;
import org.junit.Assert;
import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.atomic.ByteConstant;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.compound.numeric.Abs;
import de.umr.expressions.definition.compound.numeric.Add;
import de.umr.expressions.definition.compound.numeric.Multiply;
import de.umr.expressions.definition.logical.And;
import de.umr.expressions.definition.logical.False;
import de.umr.expressions.definition.logical.Not;
import de.umr.expressions.definition.logical.Or;
import de.umr.expressions.definition.logical.True;
import de.umr.expressions.definition.predicate.Equal;
import de.umr.expressions.definition.predicate.Less;
import de.umr.expressions.definition.predicate.Unequal;
import de.umr.expressions.translation.ExpressionTranslator;
import de.umr.lambda.ql.lang.FunctionMapping;
import de.umr.lambda.ql.lang.generated.EPQLLexer;
import de.umr.lambda.ql.lang.generated.EPQLParser;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor.Context;
import de.umr.lambda.ql.lang.visitor.expressions.ExpressionVisitor;
import de.umr.lambda.ql.util.SingletonSchemaProvider;


/**
 * 
 */
public class ExpressionVisitorTest {

	private static final FunctionMapping FUNCTION_MAPPING = new FunctionMapping(ExpressionTranslator.INSTANCE.getAvailableExpressions());
	
	private static final EventSchema FLIGHTS_SCHEMA = new EventSchema(
	        new Attribute("time", Attribute.DataType.LONG),
	        new Attribute("icao24", Attribute.DataType.STRING),
	        new Attribute("pos", Attribute.DataType.GEOMETRY).setProperty("index", "true"),
	        new Attribute("velocity", Attribute.DataType.DOUBLE),
	        new Attribute("heading", Attribute.DataType.DOUBLE),
	        new Attribute("vertrate", Attribute.DataType.DOUBLE),
	        new Attribute("callsign", Attribute.DataType.STRING),
	        new Attribute("onground", Attribute.DataType.STRING),
	        new Attribute("alert", Attribute.DataType.STRING),
	        new Attribute("spi", Attribute.DataType.STRING),
	        new Attribute("squawk", Attribute.DataType.INTEGER),
	        new Attribute("baroaltitude", Attribute.DataType.DOUBLE),
	        new Attribute("geoaltitude", Attribute.DataType.DOUBLE),
	        new Attribute("lastposupdate", Attribute.DataType.DOUBLE),
	        new Attribute("lastcontact", Attribute.DataType.DOUBLE) 
	    );
		
	private static final SchemaProvider FLIGHTS_PROVIDER = new SingletonSchemaProvider("FLIGHTS", FLIGHTS_SCHEMA);
	
	
	@Test
	public void testPrecedenceBool1() {
		String expression = "TRUE";
		Expression expected = new True();
		Assert.assertEquals(expected, compile(expression,false));
	}
	
	@Test
	public void testPrecedenceBool2() {
		String expression = "TRUE AND FALSE";
		Expression expected = new And(new True(), new False());
		Assert.assertEquals(expected, compile(expression,false));
	}
	
	@Test
	public void testPrecedenceBool3() {
		String expression = "TRUE OR TRUE AND FALSE";
		Expression expected = new Or(new True(), new And(new True(), new False()));
		Assert.assertEquals(expected, compile(expression,false));
	}
	
	@Test
	public void testPrecedenceArith1() {
		String expression = "3 + 5 * 4";
		Expression expected = new Add(new ByteConstant(3), new Multiply(new ByteConstant(5), new ByteConstant(4)));
		Assert.assertEquals(expected, compile(expression,false));
		
	}
	
	@Test
	public void testPrecedenceArithComp() {
		String expression = "5 < 3 + 5 * 4";
		Expression expected = new Less(new ByteConstant(5), new Add(new ByteConstant(3), new Multiply(new ByteConstant(5), new ByteConstant(4))));
		Assert.assertEquals(expected, compile(expression,false));
		
	}
	
	@Test
	public void testPrecedenceArithCompNeg() {
		String expression = "NOT 5 < 3 + 5 * 4";
		Expression expected = new Not(new Less(new ByteConstant(5), new Add(new ByteConstant(3), new Multiply(new ByteConstant(5), new ByteConstant(4)))));
		Assert.assertEquals(expected, compile(expression,false));
		
	}
	
	@Test
	public void testPrecedenceArithCompAnd() {
		String expression = "5 = 3 + 5 * 4 AND 4 < 3";
		Expression expected = new And(
			new Equal(
					new ByteConstant(5), 
					new Add(new ByteConstant(3), 
							new Multiply(new ByteConstant(5), new ByteConstant(4)))),
			new Less( new ByteConstant(4), new ByteConstant(3) )
		);
		Assert.assertEquals(expected, compile(expression,false));
		
	}
	
	@Test
	public void testPrecedenceArithCompAndFun() {
		String expression = "5 = ABS(3) + 5 * 4 AND 4 < 3";
		Expression expected = new And(
			new Equal(
					new ByteConstant(5), 
					new Add(new Abs(new ByteConstant(3)), 
							new Multiply(new ByteConstant(5), new ByteConstant(4)))),
			new Less( new ByteConstant(4), new ByteConstant(3) )
		);
		Assert.assertEquals(expected, compile(expression,false));
	}
	
	
	@Test
	public void testPrecedenceArithCompAndORFun() {
		String expression = "5 = ABS(3) + 5 * 4 AND 4 < 3 OR 3 <> VELOCITY";
		Expression expected = new Or(
			new And(
				new Equal(
						new ByteConstant(5), 
						new Add(new Abs(new ByteConstant(3)), 
								new Multiply(new ByteConstant(5), new ByteConstant(4)))),
				new Less( new ByteConstant(4), new ByteConstant(3) )
			),
			new Unequal(new ByteConstant(3), new Variable("VELOCITY"))
		);
		Assert.assertEquals(expected, compile(expression,false));
		
	}
	
	private Expression compile(String in, boolean allowAggregates) {
		CharStream charStream = CharStreams.fromString(in);
        EPQLLexer lexer = new EPQLLexer(charStream);
        TokenStream tokens = new CommonTokenStream(lexer);
        EPQLParser parser = new EPQLParser(tokens);

        ExpressionVisitor visitor = new ExpressionVisitor(new Context(FLIGHTS_PROVIDER,FUNCTION_MAPPING),allowAggregates);
        return visitor.visit(parser.expression());
	}
}

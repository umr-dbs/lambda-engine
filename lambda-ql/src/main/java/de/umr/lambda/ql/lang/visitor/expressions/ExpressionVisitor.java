package de.umr.lambda.ql.lang.visitor.expressions;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKTReader;

import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.atomic.ByteConstant;
import de.umr.expressions.definition.atomic.DoubleConstant;
import de.umr.expressions.definition.atomic.FloatConstant;
import de.umr.expressions.definition.atomic.IntConstant;
import de.umr.expressions.definition.atomic.LongConstant;
import de.umr.expressions.definition.atomic.PrevVariable;
import de.umr.expressions.definition.atomic.ShortConstant;
import de.umr.expressions.definition.atomic.SpatialConstant;
import de.umr.expressions.definition.atomic.StringConstant;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.compound.numeric.Add;
import de.umr.expressions.definition.compound.numeric.Divide;
import de.umr.expressions.definition.compound.numeric.Modulo;
import de.umr.expressions.definition.compound.numeric.Multiply;
import de.umr.expressions.definition.compound.numeric.Subtract;
import de.umr.expressions.definition.logical.And;
import de.umr.expressions.definition.logical.False;
import de.umr.expressions.definition.logical.Not;
import de.umr.expressions.definition.logical.Or;
import de.umr.expressions.definition.logical.True;
import de.umr.expressions.definition.predicate.Between;
import de.umr.expressions.definition.predicate.Equal;
import de.umr.expressions.definition.predicate.Greater;
import de.umr.expressions.definition.predicate.GreaterEq;
import de.umr.expressions.definition.predicate.Less;
import de.umr.expressions.definition.predicate.LessEq;
import de.umr.expressions.definition.predicate.Unequal;
import de.umr.expressions.definition.predicate.string.Like;
import de.umr.lambda.ql.lang.QueryParseException;
import de.umr.lambda.ql.lang.generated.EPQLParser.BoolConstantContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionArithAddContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionArithMultContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionBoolAndContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionBoolBetweenContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionBoolNegatedContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionBoolOrContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionCompContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionCountContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionGenericFunctionContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExpressionParenthesisContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.NumberConstantContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.PrevAtomAttributeContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.SpatialConstantContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.StringConstantContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.VariableContext;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor;
import de.umr.lambda.ql.operators.Aggregation.AggregationAttribute;
import de.umr.lambda.ql.operators.Aggregation.AggregationAttribute.Aggregate;


/**
 * 
 */
public class ExpressionVisitor extends EPQLVisitor<Expression> {
	
	private final boolean allowAggregates;
	
	// This sucks!
	private Optional<String> countAllColumnName = Optional.empty();
	private final List<AggregationAttribute> discoveredAggregates = new ArrayList<>();

	/**
	 * Creates a new ExpressionVisitor instance
	 * @param schemaProvider
	 * @param expressionTranslator
	 */
	public ExpressionVisitor(Context ctx, boolean allowAggregates) {
		super(ctx);
		this.allowAggregates = allowAggregates;
	}
	
	/**
	 * @return the allowAggregates
	 */
	public boolean isAllowAggregates() {
		return this.allowAggregates;
	}
	
	/**
	 * @return the discovered aggregates
	 */
	public List<AggregationAttribute> getDiscoveredAggregates() {
		return this.discoveredAggregates;
	}
	
	public Optional<String> getCountAllColumn() {
		return countAllColumnName;
	}
	
	

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionBoolAnd(ExpressionBoolAndContext ctx) {
		return new And(visit(ctx.left), visit(ctx.right));
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionBoolOr(ExpressionBoolOrContext ctx) {
		return new Or(visit(ctx.left), visit(ctx.right));
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionBoolNegated(ExpressionBoolNegatedContext ctx) {
		return new Not(visit(ctx.input));
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionParenthesis(ExpressionParenthesisContext ctx) {
		return visit(ctx.expression());
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionBoolBetween(ExpressionBoolBetweenContext ctx) {
		Expression value = visit(ctx.value);
		Expression left = visit(ctx.left);
		Expression right = visit(ctx.right);
		Expression res = new Between(value, left, right);
		return (ctx.negate != null) ? new Not(res) : res;
	}
	
	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionGenericFunction(ExpressionGenericFunctionContext ctx) {
		String function = ctx.op.getText();
		List<Expression> args = ctx.args.expression().stream().map(this::visit).collect(Collectors.toList());
		
		Optional<Aggregate> aggOpt = checkAggregate(function);

		// TODO: Discuss this solution
		if ( aggOpt.isPresent() ) {
			if ( !allowAggregates )
				throw new QueryParseException("Aggregates not allowed in this expression.");
			else if ( args.size() != 1 )
				throw new QueryParseException("Illegal number of arguments for aggregation.");
			
			Expression arg = args.get(0);
			
			if ( arg instanceof Variable ) {
				AggregationAttribute agg = new AggregationAttribute(((Variable) arg).getName(), aggOpt.get());
				discoveredAggregates.add( agg );
				return new Variable(agg.getColumnName());
			}
			else
				throw new QueryParseException("Aggregates on complex expressions not allowed.");
		}
		else {
			return getGlobalContext().getFunctionMapping().getGenericFunction(function, args);
		}
	}
	
	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionCount(ExpressionCountContext ctx) {
		if ( !allowAggregates )
			throw new QueryParseException("Aggregates not allowed in this expression.");
		else if ( ctx.asterisk != null ){
			this.countAllColumnName = Optional.of(this.getGlobalContext().nextColumnName());
			return new Variable(this.countAllColumnName.get());
		}
		else {
			Expression arg = visit(ctx.exp);
			if ( arg instanceof Variable ) {
				AggregationAttribute agg = new AggregationAttribute(((Variable) arg).getName(), Aggregate.COUNT);
				discoveredAggregates.add( agg );
				return new Variable(agg.getColumnName());
			}
			else
				throw new QueryParseException("Aggregates on complex expressions not allowed.");
		}
	}

	private Optional<Aggregate> checkAggregate(String function) {
		try {
			return Optional.of(Aggregate.valueOf(function.toUpperCase()));
		} catch ( IllegalArgumentException iae ) {
			return Optional.empty();
		}
	}
	
	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionComp(ExpressionCompContext ctx) {
		Expression left = visit(ctx.left);
		Expression right = visit(ctx.right);
		
		if ( ctx.LESS() != null )
			return new Less(left, right);
		else if ( ctx.LESS_EQUALS() != null )
			return new LessEq(left, right);
		else if ( ctx.GREATER() != null )
			return new Greater(left, right);
		else if ( ctx.GREATER_EQUALS() != null )
			return new GreaterEq(left, right);
		else if ( ctx.EQUALS() != null )
			return new Equal(left, right);
		else if ( ctx.NOT_EQUALS() != null )
			return new Unequal(left, right);
		else if ( ctx.LIKE() != null )
			return new Like(left, right);
		throw new QueryParseException("Unknown comparison operation: " + ctx.cmp.getText());
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionArithMult(ExpressionArithMultContext ctx) {
		Expression left = visit(ctx.left);
		Expression right = visit(ctx.right);
		
		if ( ctx.MULTIPLY() != null )
			return new Multiply(left, right);
		else if ( ctx.DIVIDE() != null )
			return new Divide(left, right);
		else if ( ctx.MODULO() != null )
			return new Modulo(left, right);
		throw new QueryParseException("Unknown arithmetic operation: " + ctx.op.getText());
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitExpressionArithAdd(ExpressionArithAddContext ctx) {
		Expression left = visit(ctx.left);
		Expression right = visit(ctx.right);
		
		if ( ctx.ADD() != null )
			return new Add(left, right);
		else if ( ctx.SUBTRACT() != null )
			return new Subtract(left, right);

		throw new QueryParseException("Unknown arithmetic operation: " + ctx.op.getText());
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitVariable(VariableContext ctx) {
		return new Variable(parseVariable(ctx));
	}
	
	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitPrevAtomAttribute(PrevAtomAttributeContext ctx) {
		int prev = ctx.num != null ? Integer.parseInt(ctx.num.getText()) : 1;
		return new PrevVariable(parseVariable(ctx.variable()), prev);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitBoolConstant(BoolConstantContext ctx) {
		return (ctx.TRUE() != null) ? new True() : new False(); 
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitNumberConstant(NumberConstantContext ctx) {
		String s = ctx.NUMBER().getText().toLowerCase();
		if ( s.endsWith("f") )
			return new FloatConstant(Float.parseFloat(s.substring(0,s.length()-1)));
		
		else if (s.endsWith("d") || s.contains("."))
            return new DoubleConstant(Double.parseDouble(s.replace("d", "")));
        else {
        	Long parsed = Long.parseLong(s);
        	if ( Byte.MIN_VALUE <= parsed && Byte.MAX_VALUE >= parsed )
        		return new ByteConstant(parsed.byteValue());
        	else if ( Short.MIN_VALUE <= parsed && Short.MAX_VALUE >= parsed ) 
        		return new ShortConstant(parsed.shortValue());
        	else if ( Integer.MIN_VALUE <= parsed && Integer.MAX_VALUE >= parsed ) 
        		return new IntConstant(parsed.intValue());
        	else
        		return new LongConstant(parsed);
        }
	}
	
	

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitStringConstant(StringConstantContext ctx) {
		if (ctx.STRING() != null)
            return new StringConstant(ctx.STRING().getText().replace("\"", ""));
        else
            return new StringConstant(ctx.STRING_SINGLE_QUOTED().getText().replace("'", ""));
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Expression visitSpatialConstant(SpatialConstantContext ctx) {
		String wkt = ctx.getText().replace("\"","").replace("'","");
		try {
			return new SpatialConstant(new WKTReader().read(wkt));
		}
		catch (ParseException ex) {
			throw new QueryParseException("Unable to parse WKT-String: " + ex.getMessage(),ex);
		}
	}
}

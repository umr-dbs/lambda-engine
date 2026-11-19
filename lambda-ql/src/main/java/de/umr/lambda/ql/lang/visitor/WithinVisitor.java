package de.umr.lambda.ql.lang.visitor;

import de.umr.expressions.definition.atomic.LongConstant;
import de.umr.lambda.ql.lang.generated.EPQLParser.WithinClauseContext;
import de.umr.lambda.ql.lang.visitor.expressions.TimeExpressionVisitor;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Within;


/**
 * 
 */
public class WithinVisitor extends EPQLVisitor<Within> {
	
	private final LogicalOperator input;

	/**
	 * Creates a new WithinVisitor instance
	 * @param ctx
	 */
	public WithinVisitor(Context ctx, LogicalOperator input) {
		super(ctx);
		this.input = input;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Within visitWithinClause(WithinClauseContext ctx) {
		TimeExpressionVisitor tev = new TimeExpressionVisitor(getGlobalContext());
		LongConstant left = new LongConstant(tev.visit(ctx.begin));
		LongConstant right = new LongConstant(tev.visit(ctx.end));
		return new Within(input, left, right);
	}
	
	

}

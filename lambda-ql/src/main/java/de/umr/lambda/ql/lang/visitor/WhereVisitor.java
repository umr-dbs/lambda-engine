package de.umr.lambda.ql.lang.visitor;

import de.umr.lambda.ql.lang.generated.EPQLParser.WhereClauseContext;
import de.umr.lambda.ql.lang.visitor.expressions.ExpressionVisitor;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Selection;


/**
 * 
 */
public class WhereVisitor extends EPQLVisitor<Selection> {

	private final ExpressionVisitor ev;
	
	private final LogicalOperator input;
	
	/**
	 * Creates a new WhereVisitor instance
	 * @param ctx
	 */
	public WhereVisitor(Context ctx, LogicalOperator input) {
		super(ctx);
		this.ev = new ExpressionVisitor(ctx, false);
		this.input = input;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Selection visitWhereClause(WhereClauseContext ctx) {
		return new Selection(input, ev.visit(ctx.expression()));
	}
}

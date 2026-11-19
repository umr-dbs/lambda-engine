package de.umr.lambda.ql.lang.visitor;

import de.umr.lambda.ql.lang.generated.EPQLParser.LimitClauseContext;
import de.umr.lambda.ql.operators.Limit;
import de.umr.lambda.ql.operators.LogicalOperator;


/**
 * 
 */
public class LimitVisitor extends EPQLVisitor<Limit> {
	
	private final LogicalOperator input;

	/**
	 * Creates a new WithinVisitor instance
	 * @param ctx
	 */
	public LimitVisitor(Context ctx, LogicalOperator input) {
		super(ctx);
		this.input = input;
	}
	
	

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Limit visitLimitClause(LimitClauseContext ctx) {
		return new Limit(input, Long.parseLong(ctx.num.getText()));
	}
}

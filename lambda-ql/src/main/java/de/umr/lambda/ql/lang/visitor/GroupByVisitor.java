package de.umr.lambda.ql.lang.visitor;

import de.umr.expressions.definition.Expression;
import de.umr.lambda.ql.lang.generated.EPQLParser.GroupByClauseContext;
import de.umr.lambda.ql.lang.visitor.expressions.ExpressionVisitor;
import de.umr.lambda.ql.lang.visitor.grouping.GroupByDescription;

/**
 * 
 */
public class GroupByVisitor extends EPQLVisitor<GroupByDescription> {

	/**
	 * Creates a new GroupByVisitor instance
	 * @param ctx
	 */
	public GroupByVisitor(Context ctx) {
		super(ctx);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public GroupByDescription visitGroupByClause(GroupByClauseContext ctx) {
		if ( ctx == null )
			return new GroupByDescription();
		else if ( ctx.havingClause() == null ){
			return new GroupByDescription(parseVariables(ctx.variable()));
		}
		else {
			ExpressionVisitor ev = new ExpressionVisitor(getGlobalContext(), true);
			Expression exp = ev.visit(ctx.havingClause().expression());
			return new GroupByDescription(parseVariables(ctx.variable()), exp, ev.getDiscoveredAggregates(), ev.getCountAllColumn());
		}
	}
}

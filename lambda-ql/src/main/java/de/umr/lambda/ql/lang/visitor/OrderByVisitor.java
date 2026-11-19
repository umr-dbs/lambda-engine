package de.umr.lambda.ql.lang.visitor;

import java.util.List;
import java.util.stream.Collectors;

import de.umr.lambda.ql.lang.generated.EPQLParser.OrderByClauseContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.OrderByEntryContext;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Sort;
import de.umr.lambda.ql.operators.Sort.SortAttribute;
import de.umr.lambda.ql.operators.Sort.SortAttribute.Mode;


/**
 * 
 */
public class OrderByVisitor extends EPQLVisitor<Sort> {
	
	private final LogicalOperator input;

	/**
	 * Creates a new WithinVisitor instance
	 * @param ctx
	 */
	public OrderByVisitor(Context ctx, LogicalOperator input) {
		super(ctx);
		this.input = input;
	}
	
	

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Sort visitOrderByClause(OrderByClauseContext ctx) {
		List<SortAttribute> attribs = ctx.orderByList().orderByEntry().stream()
			.map(this::getAttrib)
			.collect(Collectors.toList());
		return new Sort(input, attribs);
	}
	
	private SortAttribute getAttrib(OrderByEntryContext ctx) {
		return ctx.DESC() != null 
			? new SortAttribute(parseVariable(ctx.variable()), Mode.DESCENDING) 
			: new SortAttribute(parseVariable(ctx.variable()));
	}
}

package de.umr.lambda.ql.lang.visitor;

import java.util.List;
import java.util.stream.Collectors;

import de.umr.lambda.ql.lang.generated.EPQLParser.ExFieldContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.ExtrapolationClauseContext;
import de.umr.lambda.ql.lang.visitor.expressions.ExpressionVisitor;
import de.umr.lambda.ql.lang.visitor.expressions.TimeExpressionVisitor;
import de.umr.lambda.ql.operators.Extrapolation;
import de.umr.lambda.ql.operators.Extrapolation.AttributeExtrapolation;
import de.umr.lambda.ql.operators.Extrapolation.ExtrapolationType;
import de.umr.lambda.ql.operators.LogicalOperator;


/**
 * 
 */
public class ExtrapolationVisitor extends EPQLVisitor<Extrapolation> {

	private final LogicalOperator input;
	
	/**
	 * Creates a new ExtrapolationVisitor instance
	 * @param ctx
	 */
	public ExtrapolationVisitor(Context ctx, LogicalOperator input) {
		super(ctx);
		this.input = input;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Extrapolation visitExtrapolationClause(ExtrapolationClauseContext ctx) {
		TimeExpressionVisitor tev = new TimeExpressionVisitor(getGlobalContext());
		
		long deltaT = tev.visitTimeNumber(ctx.deltaT);
		
		Extrapolation result = new Extrapolation(input, deltaT);
		
		if ( ctx.exFieldClause() != null ) {
			List<AttributeExtrapolation> exFields = ctx.exFieldClause().fields.exField()
					.stream()
					.map(this::getExtrapolation)
					.collect(Collectors.toList());
			result.setExtrapolations(exFields);
		}
		
		if ( ctx.partitionBy() != null ) {
			result.setPartitionByAttributes(parseVariables(ctx.partitionBy().variable()));
		}
		
		if ( ctx.exConditionClause() != null ) {
			ExpressionVisitor ev = new ExpressionVisitor(getGlobalContext(), false);
			result.setExtrapolationCondition(ev.visit(ctx.exConditionClause().expression()));
		}
		if ( ctx.dedupClause() != null ) {
			result.setDeduplicate( Boolean.valueOf(ctx.dedupClause().value.getText()) );
		}
		
		return result;
	}
	

	private AttributeExtrapolation getExtrapolation( ExFieldContext ctx ) {
		ExtrapolationType type = ExtrapolationType.LVCF;
		if ( ctx.type.LINEAR() != null )
			type = ExtrapolationType.LINEAR;
		return new AttributeExtrapolation( parseVariable(ctx.name), type);
	}
}

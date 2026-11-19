package de.umr.lambda.ql.lang.visitor;

import java.util.List;
import java.util.stream.Collectors;

import de.umr.lambda.ql.lang.generated.EPQLParser.MatchRecognizeClauseContext;
import de.umr.lambda.ql.lang.visitor.expressions.TimeExpressionVisitor;
import de.umr.lambda.ql.lang.visitor.pattern.MeasuresVisitor;
import de.umr.lambda.ql.lang.visitor.pattern.PatternVisitor;
import de.umr.lambda.ql.lang.visitor.pattern.SymbolVisitor;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.PatternMatching;
import de.umr.lambda.ql.operators.pattern.MeasureAttribute;
import de.umr.lambda.ql.operators.pattern.Symbol;
import de.umr.lambda.ql.operators.pattern.regex.Pattern;


/**
 * 
 */
public class MatchRecognizeVisitor extends EPQLVisitor<PatternMatching> {

	private final LogicalOperator input;
	
	/**
	 * Creates a new MatchRecognizeVisitor instance
	 * @param ctx
	 */
	public MatchRecognizeVisitor(Context ctx, LogicalOperator input) {
		super(ctx);
		this.input = input;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public PatternMatching visitMatchRecognizeClause(MatchRecognizeClauseContext ctx) {
		MeasuresVisitor mv = new MeasuresVisitor(getGlobalContext());
		SymbolVisitor   sv = new SymbolVisitor(getGlobalContext());
		PatternVisitor  pv = new PatternVisitor(getGlobalContext());
		
		
		List<MeasureAttribute> measures = ctx.measureClause().measureAttributes.measureAttribute()
				.stream().map(mv::visit).collect(Collectors.toList());
		
		
		List<Symbol> symbols = ctx.defineClause().symbolDefinition().stream()
				.map(sv::visitSymbolDefinition)
				.collect(Collectors.toList());
		
		
		Pattern pattern = pv.visitPatternClause(ctx.patternClause());
		
		PatternMatching result = null;
		
		if ( ctx.patternWindow() != null ) {
			TimeExpressionVisitor tev = new TimeExpressionVisitor(getGlobalContext());
			result = new PatternMatching(input, symbols, pattern, measures, tev.visitTimeNumber(ctx.patternWindow().time));
		}
		else {
			result = new PatternMatching(input, symbols, pattern, measures);
		}

		if ( ctx.partitionBy() != null ) {
			result.setPartitionByAttributes( parseVariables(ctx.partitionBy().variable()) );
		}
		
		return result;
	}
}

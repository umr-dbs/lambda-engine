package de.umr.lambda.ql.lang.visitor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.lambda.ql.lang.generated.EPQLParser.ProjectionListContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.SelectClauseContext;
import de.umr.lambda.ql.lang.visitor.grouping.GroupByDescription;
import de.umr.lambda.ql.lang.visitor.select.ProjectionListVisitor;
import de.umr.lambda.ql.operators.Aggregation;
import de.umr.lambda.ql.operators.Aggregation.AggregationAttribute;
import de.umr.lambda.ql.operators.Distinct;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Projection;
import de.umr.lambda.ql.operators.Projection.ProjectionAttribute;
import de.umr.lambda.ql.operators.Selection;


/**
 * 
 */
public class SelectVisitor extends EPQLVisitor<LogicalOperator> {
	
	private final LogicalOperator source;
	
	private final GroupByDescription grouping;
	
	/**
	 * Creates a new SelectVisitor instance
	 * @param schemaProvider
	 * @param expressionTranslator
	 */
	public SelectVisitor(Context ctx, LogicalOperator source, GroupByDescription grouping) {
		super(ctx);
		this.source = source;
		this.grouping = grouping;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitSelectClause(SelectClauseContext ctx) {
		boolean distinct = ctx.DISTINCT() != null;
		
		LogicalOperator result = source;
		
		// Not select *
		if ( ctx.asterisk == null ) {
			result = processProjectionList(ctx.projectionList(), result);
		}
		
		if ( distinct ) {
			List<String> allAttribNames = new ArrayList<>();
			result.getSchema().forEach(x -> allAttribNames.add(x.getName()));
			result = new Distinct(result, allAttribNames);
		}
		return result;
	}

	private LogicalOperator processProjectionList(ProjectionListContext ctx, LogicalOperator in) {
		ProjectionListVisitor alv = new ProjectionListVisitor(getGlobalContext());
		
		List<ProjectionAttribute> pas = ctx.projectionAttribute()
				.stream()
				.map(alv::visitProjectionAttribute)
				.collect(Collectors.toList());
		
		Set<AggregationAttribute> aggregates = new HashSet<>(alv.getDiscoveredAggregates());
		aggregates.addAll(grouping.getDiscoveredAggregates());
		
		
		Optional<String> countAllColumn = alv.getCountAllColumn();
		
		// Maybe having specified countALl
		if (!countAllColumn.isPresent()) {
			countAllColumn = grouping.getCountAllColumn();
		}
				
		LogicalOperator result = in;
		
		// We have aggregates
		if ( countAllColumn.isPresent() || !aggregates.isEmpty() || !grouping.getColumns().isEmpty() ) {
			result = new Aggregation(result, 
					countAllColumn,
					new ArrayList<>(aggregates),
					grouping.getColumns());
		}
		
		if ( grouping.getHaving().isPresent() ) {
			Map<String,Expression> rewrites = pas.stream()
					.collect(Collectors.toMap(x->x.getName().toUpperCase(), x->x.getExpression()));
			
			// Handle duplicate count-alls
			if ( alv.getCountAllColumn().isPresent() && grouping.getCountAllColumn().isPresent() ) {
				rewrites.put(grouping.getCountAllColumn().get().toUpperCase(), new Variable(alv.getCountAllColumn().get()));
			}
			
			Expression rewrittenHaving = rewriteHaving(
				grouping.getHaving().get(), 
				rewrites
			);
			result = new Selection(result, rewrittenHaving);
		}
		
//		TODO: Omit projection if possible
//		// Check if we have a "real" projection 
//		if ( !pas.stream().allMatch( x -> {
//			return x.getExpression() instanceof Variable && x.getName().equalsIgnoreCase(((Variable)x.getExpression()).getName());
//		}))
		
		result = new Projection(result, pas); 
		return result;
	}
	
	private Expression rewriteHaving( Expression in, Map<String, Expression> projections ) {
		if ( in instanceof Variable ) {
			Variable v = (Variable) in;
			Expression projection = projections.get(v.getName().toUpperCase());
			return projection != null ? projection : in;
		}
		else {
			for ( int i = 0; i < in.getArity(); i++ ) {
				in.setInput(i, rewriteHaving(in.getInput(i), projections));
			}
			return in;
		}
	}
}
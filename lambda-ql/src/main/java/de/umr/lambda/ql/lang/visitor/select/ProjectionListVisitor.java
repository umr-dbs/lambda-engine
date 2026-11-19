package de.umr.lambda.ql.lang.visitor.select;

import java.util.List;
import java.util.Optional;

import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.lambda.ql.lang.generated.EPQLParser.ProjectionAttributeContext;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor;
import de.umr.lambda.ql.lang.visitor.expressions.ExpressionVisitor;
import de.umr.lambda.ql.operators.Aggregation.AggregationAttribute;
import de.umr.lambda.ql.operators.Projection.ProjectionAttribute;


/**
 * 
 */
public class ProjectionListVisitor extends EPQLVisitor<ProjectionAttribute> {
	
	private final ExpressionVisitor ev;
	
	/**
	 * Creates a new AttributeListVisitor instance
	 */
	public ProjectionListVisitor(Context ctx) {
		super(ctx);
		this.ev = new ExpressionVisitor(ctx, true);
	}
	
	public List<AggregationAttribute> getDiscoveredAggregates() {
		return ev.getDiscoveredAggregates();
	}
	
	public Optional<String> getCountAllColumn() {
		return ev.getCountAllColumn();
	}
	
	/**
	 * @{inheritDoc}
	 */
	@Override
	public ProjectionAttribute visitProjectionAttribute(ProjectionAttributeContext ctx) {
		Expression exp = ev.visit(ctx.exp);
		String name = null;
		if ( ctx.rename != null ) {
			name = ctx.rename.getText();
		}
		// Simple case - no rename required
		else if ( exp instanceof Variable ) {
			name = ((Variable)exp).getName();
		}
		// Generate name
		else {
			name = getGlobalContext().nextColumnName();
		}
		return new ProjectionAttribute(name, exp);
	}
}

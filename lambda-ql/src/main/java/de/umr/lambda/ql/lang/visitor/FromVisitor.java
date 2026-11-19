package de.umr.lambda.ql.lang.visitor;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.predicate.Equal;
import de.umr.lambda.ql.lang.QueryParseException;
import de.umr.lambda.ql.lang.generated.EPQLParser;
import de.umr.lambda.ql.lang.generated.EPQLParser.FromClauseContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.InnerQueryContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.InnerQueryJoinRuleContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.InnerQueryQueryRuleContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.InnerQueryStreamRuleContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.JoinClauseContext;
import de.umr.lambda.ql.lang.visitor.expressions.ExpressionVisitor;
import de.umr.lambda.ql.operators.CrossProduct;
import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.Join;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Subquery;

import java.util.List;


/**
 *
 */
public class FromVisitor extends EPQLVisitor<LogicalOperator> {

	/**
	 * Creates a new FromVisitor instance
	 */
	public FromVisitor(Context ctx) {
		super(ctx);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitFromClause(FromClauseContext ctx) {
		LogicalOperator result = null;
//		if(ctx.matchClause()!=null){
//			EPQLParser.MatchClauseContext matchClauseContext = ctx.matchClause();
//			List<EPQLParser.MatchClauseAtomContext> atoms = matchClauseContext.matchClauseAtom();
//			Attribute[] attributes = new Attribute[atoms.size()];
//			for(int i = 0; i < attributes.length; i++){
//				EPQLParser.MatchClauseAtomContext atom = atoms.get(i);
//				String attributeName = atom.start.getText();
//				String attributeType = atom.stop.getText().toUpperCase();
//				Attribute.DataType dataType;
//				if(attributeType.compareTo("DOUBLE")==0)
//					dataType = Attribute.DataType.DOUBLE;
//				else if(attributeType.compareTo("INTEGER")==0)
//					dataType = Attribute.DataType.INTEGER;
//				else if(attributeType.compareTo("FLOAT")==0)
//					dataType = Attribute.DataType.FLOAT;
//				else if(attributeType.compareTo("SHORT")==0)
//					dataType = Attribute.DataType.SHORT;
//				else if(attributeType.compareTo("STRING")==0)
//					dataType = Attribute.DataType.STRING;
//				else if(attributeType.compareTo("GEOMETRY")==0)
//					dataType = Attribute.DataType.GEOMETRY;
//				else if(attributeType.compareTo("BOOLEAN")==0)
//					dataType = Attribute.DataType.BOOLEAN;
//				else if (attributeType.compareTo("BYTE")==0)
//					dataType = Attribute.DataType.BYTE;
//				else
//					dataType = Attribute.DataType.LONG;
//
//				attributes[i] = new Attribute(attributeName,dataType);
//			}
//			return new From(new EventSchema(attributes),matchClauseContext.tag.getText(),"");
//		}
		for ( InnerQueryContext iqc : ctx.innerQuery() ) {
			if ( result == null )
				result = visit(iqc);
			else
				result = new CrossProduct(result, visit(iqc));
		}
		return result;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitInnerQueryQueryRule(InnerQueryQueryRuleContext ctx) {
		StartVisitor sv = new StartVisitor(getGlobalContext());
		LogicalOperator sq = sv.visit(ctx.queryStatement());

		if ( ctx.name == null || ctx.name.getText() == null )
			throw new QueryParseException("Subqueries in FROM clause require an alias.");

		String alias = ctx.name.getText();



		return new Subquery(sq, alias);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitInnerQueryJoinRule(InnerQueryJoinRuleContext ctx) {
		JoinClauseContext joinClauseCtx = ctx.join;
		LogicalOperator left = visit(joinClauseCtx.source1);
		LogicalOperator right = visit(joinClauseCtx.source2);

		if ( joinClauseCtx.ON() != null ) {
			ExpressionVisitor ev = new ExpressionVisitor(getGlobalContext(), false);
			return new Join(left, right, ev.visit(joinClauseCtx.expression()));

		}
		else {
			Attribute al = left.getSchema().byName(joinClauseCtx.jIdent.getText());
			Attribute ar = right.getSchema().byName(joinClauseCtx.jIdent.getText());
			return new Join(left, right, new Equal(new Variable(al.getQualifiedName()),new Variable(ar.getQualifiedName())));
		}
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitInnerQueryStreamRule(InnerQueryStreamRuleContext ctx) {
		if ( ctx.alias != null ){
			return new From(getGlobalContext().getSchemaProvider(), ctx.name.getText(), ctx.alias.getText());
		}
		else {
			return new From(getGlobalContext().getSchemaProvider(), ctx.name.getText());
		}
	}
}

package de.umr.lambda.ql.lang.visitor;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.lambda.ql.lang.generated.EPQLParser;
import de.umr.lambda.ql.lang.generated.EPQLParser.CreateStreamStatementContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.DropStreamStatementContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.InsertEventStatementContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.QueryExceptContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.QuerySFWContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.QueryUnionContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.SfwQueryContext;
import de.umr.lambda.ql.lang.visitor.grouping.GroupByDescription;
import de.umr.lambda.ql.operators.Except;
import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.Match;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Union;

import java.util.List;


/**
 * 
 */
public class StartVisitor extends EPQLVisitor<LogicalOperator> {

	/**
	 * Creates a new StartVisitor instance
	 */
	public StartVisitor(Context ctx) {
		super(ctx);
	}

	@Override
	protected LogicalOperator aggregateResult(LogicalOperator aggregate, LogicalOperator nextResult) {
		if ( nextResult == null )
			return aggregate;
		else
			return super.aggregateResult(aggregate, nextResult);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitQueryUnion(QueryUnionContext ctx) {
		LogicalOperator left = visit(ctx.queryStatement(0));
		LogicalOperator right = visit(ctx.queryStatement(1));
		boolean all = ctx.all != null;
		return new Union(left, right, all);
	}


	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitQuerySFW(QuerySFWContext ctx) {
		return visitSfwQuery(ctx.sfwQuery());
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitQueryExcept(QueryExceptContext ctx) {
		LogicalOperator left = visit(ctx.queryStatement(0));
		LogicalOperator right = visit(ctx.queryStatement(1));
		boolean all = ctx.all != null;
		return new Except(left, right, all);
	}


	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitSfwQuery(SfwQueryContext ctx) {

		LogicalOperator result;
		//Check if matching clause
		if(ctx.sourceClause().matchClause() != null){
			EPQLParser.MatchClauseContext matchClauseContext = ctx.sourceClause().matchClause();
			List<EPQLParser.MatchClauseAtomContext> atoms = matchClauseContext.matchClauseAtom();
			Attribute[] attributes = new Attribute[atoms.size()];
			for(int i = 0; i < attributes.length; i++){
				EPQLParser.MatchClauseAtomContext atom = atoms.get(i);
				String attributeName = atom.start.getText();
				String attributeType = atom.stop.getText().toUpperCase();
				Attribute.DataType dataType;
				if(attributeType.compareTo("DOUBLE")==0)
					dataType = Attribute.DataType.DOUBLE;
				else if(attributeType.compareTo("INTEGER")==0)
					dataType = Attribute.DataType.INTEGER;
				else if(attributeType.compareTo("FLOAT")==0)
					dataType = Attribute.DataType.FLOAT;
				else if(attributeType.compareTo("SHORT")==0)
					dataType = Attribute.DataType.SHORT;
				else if(attributeType.compareTo("STRING")==0)
					dataType = Attribute.DataType.STRING;
				else if(attributeType.compareTo("GEOMETRY")==0)
					dataType = Attribute.DataType.GEOMETRY;
				else if(attributeType.compareTo("BOOLEAN")==0)
					dataType = Attribute.DataType.BOOLEAN;
				else if (attributeType.compareTo("BYTE")==0)
					dataType = Attribute.DataType.BYTE;
				else
					dataType = Attribute.DataType.LONG;

				attributes[i] = new Attribute(attributeName,dataType);
			}
			result = new Match(new EventSchema(attributes), "", "");
		} else {
			// From
			result = new FromVisitor(getGlobalContext()).visitFromClause(ctx.sourceClause().fromClause());
		}
		// Where
		if ( ctx.whereClause() != null ) {
			result = new WhereVisitor(getGlobalContext(), result).visitWhereClause(ctx.whereClause());
		}
		
		// Extrapolation
		if ( ctx.extrapolationClause() != null ) {
			result = new ExtrapolationVisitor(getGlobalContext(), result).visitExtrapolationClause(ctx.extrapolationClause());
		}

		// Resampling
		if ( ctx.resamplingClause() != null ) {
			result = new ResampleVisitor(getGlobalContext(), result).visitResamplingClause(ctx.resamplingClause());
		}

		// Pattern Matching
		if ( ctx.patternMatchingClause() != null ) {
			if ( ctx.patternMatchingClause().matchRecognizeClause() != null ) {
				result = new MatchRecognizeVisitor(getGlobalContext(), result).visitMatchRecognizeClause(ctx.patternMatchingClause().matchRecognizeClause());
			}
		}
		
		// GroupBy
		GroupByDescription grouping = new GroupByVisitor(getGlobalContext()).visitGroupByClause(ctx.groupByClause());
		
		// Within
		if ( ctx.withinClause() != null ) {
			result = new WithinVisitor(getGlobalContext(), result).visitWithinClause(ctx.withinClause());
		}
		
		// Window
		if ( ctx.windowClause() != null ) {
			result = new WindowVisitor(getGlobalContext(), result).visitWindowClause(ctx.windowClause());
		}
		
		// Select + grouping
		SelectVisitor sv = new SelectVisitor(getGlobalContext(), result, grouping);
		result = sv.visitSelectClause(ctx.selectClause());
		
		// Order By
		if ( ctx.orderByClause() != null ) {
			result = new OrderByVisitor(getGlobalContext(), result).visitOrderByClause(ctx.orderByClause());
		}
		
		// Limit 
		if ( ctx.limitClause() != null ) {
			result = new LimitVisitor(getGlobalContext(), result).visitLimitClause(ctx.limitClause());
		}
		
		return result;
	}

	
	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitDropStreamStatement(DropStreamStatementContext ctx) {
		throw new UnsupportedOperationException();
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitCreateStreamStatement(CreateStreamStatementContext ctx) {
		throw new UnsupportedOperationException();
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator visitInsertEventStatement(InsertEventStatementContext ctx) {
		throw new UnsupportedOperationException();
	}
}

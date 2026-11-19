package de.umr.lambda.ql.lang.visitor.grouping;

import java.util.List;
import java.util.Optional;

import de.umr.expressions.definition.Expression;
import de.umr.lambda.ql.operators.Aggregation.AggregationAttribute;

/**
 * 
 */
public class GroupByDescription {

	private List<String>				columns					= List.of();

	private Optional<Expression>		having					= Optional.empty();

	private List<AggregationAttribute>	discoveredAggregates	= List.of();

	private Optional<String>			countAllColumn			= Optional.empty();

	/**
	 * Creates a new GroupByDescription instance
	 */
	public GroupByDescription() {
	}

	/**
	 * Creates a new GroupByDescription instance
	 * 
	 * @param columns
	 */
	public GroupByDescription(List<String> columns) {
		this(columns, null, List.of(), Optional.empty());
	}

	/**
	 * Creates a new GroupByDescription instance
	 * @param columns
	 * @param having
	 * @param discoveredAggregates
	 * @param countAllColumn
	 */
	public GroupByDescription(List<String> columns, Expression having, List<AggregationAttribute> discoveredAggregates,
			Optional<String> countAllColumn) {
		this.columns = columns;
		this.having = Optional.ofNullable(having);
		this.discoveredAggregates = discoveredAggregates;
		this.countAllColumn = countAllColumn;
	}

	/**
	 * @return the columns
	 */
	public List<String> getColumns() {
		return this.columns;
	}

	/**
	 * @return the having
	 */
	public Optional<Expression> getHaving() {
		return this.having;
	}

	/**
	 * @return the discoveredAggregates
	 */
	public List<AggregationAttribute> getDiscoveredAggregates() {
		return this.discoveredAggregates;
	}

	
	/**
	 * @param columns the columns to set
	 */
	public void setColumns(List<String> columns) {
		this.columns = columns;
	}

	/**
	 * @return the countAllColumn
	 */
	public Optional<String> getCountAllColumn() {
		return this.countAllColumn;
	}
}

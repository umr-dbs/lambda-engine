/*
 * Copyright (c) 2014
 * Database Research Group, University of Marburg.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.umr.lambda.ql.operators;



import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.Attribute.DataType;
import de.umr.event.schema.EventSchema;

/**
 * Implementation of a logical aggregation operator node.
 *
 * @author Marc Seidemann
 */
public class Aggregation extends LogicalOperator {
	
	/**
	 * Models an aggregation entry. Each entry
	 * consists of an attribute and an aggregate
	 * type, e.g. <code>sum</code> or <code>max</code>.
	 *
	 * @author Marc Seidemann
	 */
	public static class AggregationAttribute {

	    /**
	     * Represents all available aggregate types.
	     */
	    public static enum Aggregate {
	        SUM,
	        COUNT,
	        MIN,
	        MAX,
	        AVG,
	        STDDEV,
	        FIRST,
	        LAST,
	        ST_MAKELINE,
	        ST_MERGETEMPORALLINE
	    }

	    /**
	     * The name of the aggregated attribute.
	     */
	    protected String attribute;
	    /**
	     * The type of aggregation.
	     */
	    protected Aggregate aggregate;

	    /**
	     * Creates a new aggregation entry.
	     *
	     * @param attribute the name of the aggregated attribute
	     * @param aggregate the aggregate type
	     */
	    public AggregationAttribute(String attribute, Aggregate aggregate) {
	        this.attribute = attribute;
	        this.aggregate = aggregate;
	    }

	    /**
	     * Returns the name of the resulting aggregate attribute column.
	     *
	     * @return the name of the aggregated attribute
	     */
	    public Attribute getOutputAttribute(EventSchema src) {
	    	return new Attribute( getColumnName(), getAttributeType(src));
	    }
	    
	    public String getColumnName() {
	    	return aggregate.name().toUpperCase() + "_" + attribute.toUpperCase();
	    }

	    /**
	     * Returns the data type of the aggregation attribute.
	     * @return the type of the attribute
	     */
	    public Attribute.DataType getAttributeType(EventSchema src) {
	    	switch ( aggregate ) {
		    	case MIN:
		    	case MAX:
		    	case FIRST:
		    	case LAST:
		    		return src.byName(attribute).getType();
		    	case COUNT:
		    		return DataType.LONG;
		    	case AVG:
		    	case STDDEV:
		    		return DataType.DOUBLE;
		    	case ST_MAKELINE:
		    	case ST_MERGETEMPORALLINE:
		    		return DataType.GEOMETRY;
		    	case SUM:
		    		return src.byName(attribute).getType().isIntegral() ? DataType.LONG : DataType.DOUBLE;
	    		default:
	    			throw new IllegalArgumentException("Unknown aggregate: " + aggregate );
	    	}
	    }

	    /**
	     * Returns the name of the attribute that should be aggregated.
	     *
	     * @return the name of the attribute that should be aggregated.
	     */
	    public String getAttributeName() {
	        return attribute;
	    }

	    /**
	     * Sets the name of the attribute that should be aggregated.
	     *
	     * @param name the name of the attribute that should be aggregated.
	     */
	    public void setAttributeName(String name) {
	        this.attribute = name;
	    }

	    /**
	     * Returns the type of aggregation,
	     * e.g. <code>sum</code> or <code>max</code>.
	     *
	     * @return the type of aggregation
	     */
	    public Aggregate getType() {
	        return aggregate;
	    }

	    @Override
	    public boolean equals(Object obj) {
	        if (obj instanceof AggregationAttribute) {
	            AggregationAttribute att = (AggregationAttribute)obj;
	            return att.aggregate == aggregate && att.attribute.equals(attribute);
	        } else
	            return false;
	    }

		/**
		 * @{inheritDoc}
		 */
		@Override
		public String toString() {
			return String.format("%s(%s)", this.aggregate.name(), this.attribute);
		}
	    
	    
	}
	

    /**
     * The input operator.
     */
    protected LogicalOperator input;
    
    protected List<String> groupByAttribtues = Collections.emptyList();
    
    private Optional<String> countAllColumn;
    
    /**
     * Stores all aggregated attributes and the corresponding aggregation type
     */
    protected List<AggregationAttribute> aggregates;

    /**
     * Creates a new logical aggregation operator.
     *
     * @param input the input operator
     * @param aggregates the list of aggregates to be calculated
     */
    public Aggregation(LogicalOperator input, Optional<String> countAllColumn, List<AggregationAttribute> aggregates) {
    	this(input,countAllColumn,aggregates,List.of());
    }
    
    /**
     * Creates a new logical aggregation operator.
     *
     * @param input the input operator
     * @param aggregates the list of aggregates to be calculated
     */
    public Aggregation(LogicalOperator input, Optional<String> countAllColumn, List<AggregationAttribute> aggregates, List<String> groupByAttributes) {
        this.input = input;
        this.countAllColumn = countAllColumn;
        this.aggregates = aggregates;
        this.groupByAttribtues = groupByAttributes;
        setInput(input);
    }

    /**
     * Returns the input node.
     *
     * @return the input node
     */
    public LogicalOperator getInput() {
        return input;
    }

    /**
     * Sets the input node.
     *
     * @param node the new input node
     */
    public void setInput(LogicalOperator node) {
        this.input = node;
    }
    
    public boolean isCountAll() {
    	return countAllColumn.isPresent();
    }
    
	/**
	 * @return the countAllColumn
	 */
	public Optional<String> getCountAllColumn() {
		return this.countAllColumn;
	}

	/**
     * Returns the aggregated attributes and the corresponding aggregation.
     *
     * @return the aggregation entries
     */
    public List<AggregationAttribute> getAggregates() {
        return aggregates;
    }
    
	/**
	 * @return the groupByAttribtues
	 */
	public List<String> getGroupByAttribtues() {
		return this.groupByAttribtues;
	}
	
	/**
	 * @param groupByAttribtues the groupByAttribtues to set
	 */
	public void setGroupByAttribtues(List<String> groupByAttribtues) {
		this.groupByAttribtues = groupByAttribtues;
	}

	@Override
    public EventSchema getSchema() {
        EventSchema iSchema = input.getSchema();
        List<Attribute> result = new ArrayList<>();
        
        for ( String group : groupByAttribtues ) {
            Attribute attribute = new Attribute(iSchema.byName(group));
            //Aggregate Attributes do not carry over qualifiers from subqueries.
            //Therefore, Group-By attributes lose theirs.
            //TODO: Is this behaviour standard SQL?
            attribute.setQualifier(null);
            result.add( attribute );
        }
        if ( countAllColumn.isPresent() ) {
        	result.add( new Attribute(countAllColumn.get(), DataType.LONG ) );
        }
        
        for ( AggregationAttribute aa : aggregates ) {
        	result.add( aa.getOutputAttribute(iSchema) );
        }
        return new EventSchema(result);
    }

    @Override
    public void setInput(LogicalOperator input, int i) {
        setInput(input);
    }

    @Override
    public int getInputCount() {
        return 1;
    }

    @Override
    public LogicalOperator getInput(int i) {
        return getInput();
    }

    @Override
    public String toString() {
        String res = "";
        for ( String ga : groupByAttribtues )
        	res += ga + ", ";
        if ( countAllColumn.isPresent() )
        	res += "COUNT(*), ";
        
        for(AggregationAttribute entry : aggregates)
            res += entry + ", ";
        if (!res.isEmpty())
            res = res.substring(0, res.length()-2);
        return '\u03B1' + "["+res+"]";
    }
}

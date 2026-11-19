/**
 * 
 */
package de.umr.lambda.ql.operators;

import java.util.Collections;
import java.util.List;

import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.logical.True;


/**
 * @author koerberm
 *
 */
public class Extrapolation extends LogicalOperator {
	
	public static enum ExtrapolationType {
    	LVCF, LINEAR;
    }
	
	public static class AttributeExtrapolation {
		
		private final String attribute;
		
		private final ExtrapolationType type;

		/**
		 * Creates a new AttributeExtrapolation instance
		 * @param attribute
		 * @param type
		 */
		public AttributeExtrapolation(String attribute, ExtrapolationType type) {
			this.attribute = attribute.toUpperCase();
			this.type = type;
		}

		/**
		 * @return the attribute
		 */
		public String getAttribute() {
			return this.attribute;
		}

		
		/**
		 * @return the type
		 */
		public ExtrapolationType getType() {
			return this.type;
		}

		/**
		 * @{inheritDoc}
		 */
		@Override
		public int hashCode() {
			final int prime = 31;
			int result = 1;
			result = prime * result + ((this.attribute == null) ? 0 : this.attribute.hashCode());
			result = prime * result + ((this.type == null) ? 0 : this.type.hashCode());
			return result;
		}

		/**
		 * @{inheritDoc}
		 */
		@Override
		public boolean equals(Object obj) {
			if ( this == obj )
				return true;
			if ( obj == null )
				return false;
			if ( getClass() != obj.getClass() )
				return false;
			AttributeExtrapolation other = (AttributeExtrapolation) obj;
			if ( this.attribute == null ) {
				if ( other.attribute != null )
					return false;
			}
			else if ( !this.attribute.equals(other.attribute) )
				return false;
			if ( this.type != other.type )
				return false;
			return true;
		}
	}
	
	
	/**
     * The selection input.
     */
    private LogicalOperator input;
    
    private long deltaT;
    
    private boolean deduplicate = false;
    
    private Expression extrapolationCondition = new True();
    
    private List<AttributeExtrapolation> extrapolations = Collections.emptyList();
    
    private List<String> partitionByAttributes = Collections.emptyList();
    
    
	/**
	 * Creates a new Extrapolation instance
	 * @param input
	 * @param deltaT
	 */
	public Extrapolation(LogicalOperator input, long deltaT) {
		this.input = input;
		this.deltaT = deltaT;
	}
	
	/**
	 * @return the input
	 */
	public LogicalOperator getInput() {
		return this.input;
	}

	/**
	 * @param input the input to set
	 */
	public void setInput(LogicalOperator input) {
		this.input = input;
	}

	/**
	 * @return the deltaT
	 */
	public long getDeltaT() {
		return this.deltaT;
	}

	/**
	 * @param deltaT the deltaT to set
	 */
	public void setDeltaT(long deltaT) {
		this.deltaT = deltaT;
	}
	
	/**
	 * @return the deduplicate
	 */
	public boolean isDeduplicate() {
		return this.deduplicate;
	}
	
	/**
	 * @param deduplicate the deduplicate to set
	 */
	public void setDeduplicate(boolean deduplicate) {
		this.deduplicate = deduplicate;
	}

	
	/**
	 * @return the extrapolationCondition
	 */
	public Expression getExtrapolationCondition() {
		return this.extrapolationCondition;
	}

	
	/**
	 * @param extrapolationCondition the extrapolationCondition to set
	 */
	public void setExtrapolationCondition(Expression extrapolationCondition) {
		this.extrapolationCondition = extrapolationCondition;
	}

	/**
	 * @return the extrapolations
	 */
	public List<AttributeExtrapolation> getExtrapolations() {
		return this.extrapolations;
	}

	/**
	 * @param extrapolations the extrapolations to set
	 */
	public void setExtrapolations(List<AttributeExtrapolation> extrapolations) {
		this.extrapolations = extrapolations;
	}

	/**
	 * @return the partitionByAttributes
	 */
	public List<String> getPartitionByAttributes() {
		return this.partitionByAttributes;
	}

	
	/**
	 * @param partitionByAttributes the partitionByAttributes to set
	 */
	public void setPartitionByAttributes(List<String> partitionByAttributes) {
		this.partitionByAttributes = partitionByAttributes;
	}



	/**
	 * @{inheritDoc}
	 */
	@Override
	public EventSchema getSchema() {
		return input.getSchema();
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public void setInput(LogicalOperator input, int i) {
		if ( i != 0 )
			throw new IllegalArgumentException("Extrapolation has a single input.");
		this.input = input;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public int getInputCount() {
		return 1;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public LogicalOperator getInput(int i) {
		if ( i != 0 )
			throw new IllegalArgumentException("Extrapolation has a single input.");
		return input;
	}

}

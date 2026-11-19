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
import java.util.Arrays;
import java.util.List;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.bindings.Bindings;

/**
 * Implementation of a logical projection operator node.
 *
 * @author Marc Seidemann
 */
public class Projection extends LogicalOperator {
	
	
	public static class ProjectionAttribute {
		
		private String name;
		
		private Expression expression;
		
		/**
		 * Creates a new ProjectionAttribute instance
		 * @param name
		 * @param expression
		 */
		public ProjectionAttribute(String name, Expression expression) {
			this.name = name;
			this.expression = expression;
		}
		
		/**
		 * Creates a new ProjectionAttribute instance
		 * @param name
		 */
		public ProjectionAttribute(String name) {
			this(name, new Variable(name));
		}


		/**
		 * @return the name
		 */
		public String getName() {
			return this.name;
		}

		
		/**
		 * @param name the name to set
		 */
		public void setName(String name) {
			this.name = name;
		}

		
		/**
		 * @return the expression
		 */
		public Expression getExpression() {
			return this.expression;
		}

		
		/**
		 * @param expression the expression to set
		 */
		public void setExpression(Expression expression) {
			this.expression = expression;
		}
		
		@Override
		public String toString() {
			return name + ": " + expression;
		}
	}
	
	

    /**
     * The projection input.
     */
    protected LogicalOperator input;
    /**
     * The list of projected attribute names.
     */
    
    private List<ProjectionAttribute> projections;

    /**
     * Creates a new logical projection operator.
     *
     * @param input the projection input
     * @param attributeNames the projected attribute names
     */
    public Projection(LogicalOperator input, List<ProjectionAttribute> projections) {
        this.input = input;
        this.projections = projections;
    }

    /**
     * Creates a new logical projection operator.
     *
     * @param input the projection input
     * @param attributes the projected attribute names
     */
    public Projection(LogicalOperator input, ProjectionAttribute... projections) {
        this(input,Arrays.asList(projections));
    }
    
	/**
	 * @return the projections
	 */
	public List<ProjectionAttribute> getProjections() {
		return this.projections;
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


    @Override
    public EventSchema getSchema() {
    	List<Attribute> result = new ArrayList<>();
    	for ( ProjectionAttribute pa : projections ) {
    		result.add(new Attribute(pa.getName(), pa.getExpression().getDataType(input.getSchema(), new Bindings())));
    	}
        return new EventSchema(result);
        
    }

    @Override
    public void setInput(LogicalOperator input, int i) {
        setInput(input);
    }

    @Override
    public String toString() {
        return '\u03C0' + projections.toString();
    }

    @Override
    public int getInputCount() {
        return 1;
    }

    @Override
    public LogicalOperator getInput(int i) {
        return getInput();
    }
}


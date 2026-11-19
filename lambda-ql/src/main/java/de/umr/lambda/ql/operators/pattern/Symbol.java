/*
 * Copyright (c) 2015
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
package de.umr.lambda.ql.operators.pattern;

import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.logical.True;

/**
 * Representation of an symbol, i.e. the atomic unit of
 * a pattern expression.
 *
 * @author Marc Seidemann
 */
public class Symbol {

    /** The condition that defines the given symbol */
    private Expression condition;

    /** The symbol to be represented */
    private char symbol;

    /**
     * Creates a new symbol without variable binding, accepting all inputs.
     *
     * @param symbol the symbol representing this pattern
     */
    public Symbol(char symbol) {
        this(symbol, new True());
    }

    /**
     * Creates a new symbol without variable binding, accepting only such
     * states evaluating the given condition to true
     *
     * @param symbol the symbol representing this pattern
     * @param condition the condition defining the symbol
     */
    public Symbol(char symbol, Expression condition) {
        this.symbol = symbol;
		this.condition = condition;
    }

    /**
     * Returns the symbol representation.
     *
     * @return the symbol representation
     */
    public char getSymbol() {
        return symbol;
    }

    /**
     * Returns the condition for this symbol.
     *
     * @return the condition defining this symbol
     */
    public Expression getCondition() {
        return condition;
    }

    /**
     * Sets the condition for this symbol.
     *
     * @param condition the condition for this symbol
     */
    public void setCondition(Expression condition) {
        this.condition = condition;
    }
    
    

	/**
	 * @{inheritDoc}
	 */
	@Override
	public String toString() {
		return String.format("%s AS %s", this.symbol, this.condition);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public int hashCode() {
		final int prime = 31;
		int result = 1;
		result = prime * result + ((this.condition == null) ? 0 : this.condition.hashCode());
		result = prime * result + this.symbol;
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
		Symbol other = (Symbol) obj;
		if ( this.condition == null ) {
			if ( other.condition != null )
				return false;
		}
		else if ( !this.condition.equals(other.condition) )
			return false;
		if ( this.symbol != other.symbol )
			return false;
		return true;
	}
}

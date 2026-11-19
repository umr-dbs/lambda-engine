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
package de.umr.lambda.ql.operators.pattern;

/**
 * Models an attribute declaration in the measures clause.
 *
 * @author Marc Seidemann
 */
public class MeasureAttribute {

    /**
     * The measurement functions.
     */
    public enum MeasureFunction {
        LAST,
        FIRST,
        ST_MAKETEMPORALLINE
    }

    /**
     * The name of the symbol this attribute refers to.
     */
    private String symbolName;
    /**
     * The identifier of the symbol`s attribute
     */
    private String attributeName;
    /**
     * The optional renaming.
     */
    private String renaming;
    /**
     * The optional measurement function.
     */
    private MeasureFunction function;

    public MeasureAttribute(String symbolName, String attributeName, String renaming) {
    	this(symbolName,attributeName,renaming,null);
    }
    
    public MeasureAttribute(String symbolName, String attributeName, String renaming, MeasureFunction function) {
        this.symbolName = symbolName;
        this.attributeName = attributeName.toUpperCase();
        this.renaming = renaming;
        this.function = function;
    }

    /**
     * Returns the symbol name.
     *
     * @return the name of the symbol
     */
    public String getSymbolName() {
        return symbolName;
    }

    public void setSymbolName(String symbolName) {
        this.symbolName = symbolName;
    }

    /**
     * Returns the attribute`s name.
     *
     * @return the name of the attribute
     */
    public String getAttributeName() {
        return attributeName;
    }

    public void setAttributeName(String attributeName) {
        this.attributeName = attributeName.toUpperCase();
    }

    public String getRenaming() {
        return renaming;
    }

    public void setRenaming(String renaming) {
        this.renaming = renaming;
    }

    public MeasureFunction getFunction() {
        return function;
    }

    public void setFunction(MeasureFunction function) {
        this.function = function;
    }
    
    

	/**
	 * @{inheritDoc}
	 */
	@Override
	public String toString() {
		if ( function != null )
			return String.format("%s(%s.%s) AS %s]",
				this.function, this.symbolName, this.attributeName, this.renaming);
		else
			return String.format("%s.%s AS %s]",
					this.symbolName, this.attributeName, this.renaming);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public int hashCode() {
		final int prime = 31;
		int result = 1;
		result = prime * result + ((this.attributeName == null) ? 0 : this.attributeName.hashCode());
		result = prime * result + ((this.function == null) ? 0 : this.function.hashCode());
		result = prime * result + ((this.renaming == null) ? 0 : this.renaming.hashCode());
		result = prime * result + ((this.symbolName == null) ? 0 : this.symbolName.hashCode());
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
		MeasureAttribute other = (MeasureAttribute) obj;
		if ( this.attributeName == null ) {
			if ( other.attributeName != null )
				return false;
		}
		else if ( !this.attributeName.equals(other.attributeName) )
			return false;
		if ( this.function != other.function )
			return false;
		if ( this.renaming == null ) {
			if ( other.renaming != null )
				return false;
		}
		else if ( !this.renaming.equals(other.renaming) )
			return false;
		if ( this.symbolName == null ) {
			if ( other.symbolName != null )
				return false;
		}
		else if ( !this.symbolName.equals(other.symbolName) )
			return false;
		return true;
	}
    
}

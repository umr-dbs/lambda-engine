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

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.lambda.ql.operators.pattern.MeasureAttribute;
import de.umr.lambda.ql.operators.pattern.Symbol;
import de.umr.lambda.ql.operators.pattern.regex.Pattern;

/**
 * Implementation of a pattern matching node.
 *
 * @author Marc Seidemann
 *
 */
public class PatternMatching extends LogicalOperator {

    /**
     * The input to match.
     */
    private LogicalOperator input;
    
    private List<Symbol> symbols;
    
    private Pattern pattern;

    /**
     * The list of measured attributes.
     */
    private List<MeasureAttribute> attributes;

    /**
     * The list of attributes by which the pattern evaluation will be partitioned.
     */
    private List<String> partitionByAttributes = Collections.emptyList();

    /**
     * The time window (in milliseconds) within which a match needs to occur.
     * If not specified, this will be Long.MAX_VALUE.
     */
    private long within;

    /**
     * Creates a new pattern matcher.
     *
     * @param input the input operator
     * @param pattern the pattern to match
     * @param attributes the output schema definition
     */
    public PatternMatching(LogicalOperator input, List<Symbol> symbols, Pattern pattern, List<MeasureAttribute> attributes) {
    	this(input,symbols,pattern,attributes,Long.MAX_VALUE);
    }

    /**
     * Creates a new pattern matcher.
     *
     * @param input the input operator
     * @param pattern the pattern to match
     * @param attributes the output schema definition
     */
    public PatternMatching(LogicalOperator input, List<Symbol> symbols, Pattern pattern, List<MeasureAttribute> attributes, long within) {
        this.input = input;
        this.symbols = symbols;
        this.pattern = pattern;
        this.attributes = attributes;
        this.within = within;
    }
    
	/**
	 * @return the symbols
	 */
	public List<Symbol> getSymbols() {
		return this.symbols;
	}

	
	/**
	 * @return the pattern
	 */
	public Pattern getPattern() {
		return this.pattern;
	}

	/**
     * Returns the pattern matching input.
     *
     * @return the input operator
     */
    public LogicalOperator getInput() {
        return input;
    }

    /**
     * Returns the measured attributes.
     *
     * @return the list of attributes to be measured
     */
    public List<MeasureAttribute> getAttributes() {
        return attributes;
    }

    /**
     * Returns the time window in milliseconds.
     * @return The time window in milliseconds.
     */
    public long getWithin() {
        return within;
    }

    @Override
    public EventSchema getSchema() {
        // Infers the schema from the defined attributes
    	EventSchema s = input.getSchema();
        List<Attribute> result = new ArrayList<>(attributes.size());
        for(int i = 0; i < attributes.size(); i++) {
            Attribute att = new Attribute(s.byName(attributes.get(i).getAttributeName()));
            att.setName(attributes.get(i).getRenaming());
            result.add(att);
        }
        return new EventSchema(result);
    }

    @Override
    public void setInput(LogicalOperator input, int i) {
        this.input = input;
    }

    @Override
    public int getInputCount() {
        return 1;
    }

    @Override
    public LogicalOperator getInput(int i) {
        return input;
    }

    public List<String> getPartitionByAttributes() {
        return partitionByAttributes;
    }

    public void setPartitionByAttributes(List<String> partitionByAttributes) {
        this.partitionByAttributes = partitionByAttributes;
    }
}

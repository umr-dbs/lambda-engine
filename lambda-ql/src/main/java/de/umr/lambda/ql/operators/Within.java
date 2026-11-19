package de.umr.lambda.ql.operators;

import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.atomic.LongConstant;

/**
 * Created by seidemann on 24.01.2017.
 */
public class Within extends LogicalOperator {

    protected long start, end;
    protected LogicalOperator input;

    public Within(LogicalOperator input, long start, long end) {
        this.input = input;
        this.start = start;
        this.end = end;
    }

    public Within(LogicalOperator input, LongConstant start, LongConstant end) {
        this(input, start.getValue(), end.getValue());
    }

    @Override
    public EventSchema getSchema() {
        return input.getSchema();
    }

    @Override
    public void setInput(LogicalOperator input, int i) {
        if (i == 0)
            this.input = input;
        else
            throw new IndexOutOfBoundsException();
    }

    @Override
    public int getInputCount() {
        return 1;
    }

    @Override
    public LogicalOperator getInput(int i) {
        if (i == 0)
            return input;
        else
            throw new IndexOutOfBoundsException();
    }

    public long getStart() {
        return start;
    }

    public long getEnd() {
        return end;
    }

	/**
	 * @{inheritDoc}
	 */
	@Override
	public String toString() {
		return String.format("Within [%s, %s]", this.start, this.end);
	}
    
    
}

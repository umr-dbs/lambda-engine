package de.umr.lambda.ql.operators;

import de.umr.event.schema.EventSchema;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Implementation of a logical Resampler operator.
 */
public class Resampler extends LogicalOperator {

    /**
     * Input for resampling.
     */
    private LogicalOperator input;
    /**
     * Interval for sampling.
     */
    private final long interval;
    /**
     * Reference timestamp from which sampling is started.
     */
    private final Long referenceTimestamp;
    /**
     * Specified interpolation methods for fields in the input.
     */
    private List<FieldInterpolation> interpolations;

    public static class FieldInterpolation {

        private final String attribute;

        private final InterpolationMethod method;

        public FieldInterpolation(String attribute, InterpolationMethod method) {
            this.attribute = attribute;
            this.method = method;
        }

        public String getAttribute() {
            return attribute;
        }

        public InterpolationMethod getMethod() {
            return method;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            FieldInterpolation that = (FieldInterpolation) o;
            return attribute.equals(that.attribute) && method == that.method;
        }

        @Override
        public int hashCode() {
            return Objects.hash(attribute, method);
        }

        public enum InterpolationMethod { LINEAR, LVCF }
    }

    /**
     * Creates a Resampler without a reference timestamp
     * @param input the input operator
     * @param interval the sample interval
     */
    public Resampler(LogicalOperator input, long interval) {
        this(input, interval, null);
    }

    /**
     * Creates a Resampler with a reference timestamp
     * @param input the input operator
     * @param interval the sample interval
     * @param referenceTimestamp the reference timestamp
     */
    public Resampler(LogicalOperator input, long interval, Long referenceTimestamp) {
        this.input = input;
        this.interval = interval;
        this.referenceTimestamp = referenceTimestamp;
    }

    @Override
    public EventSchema getSchema() {
        return input.getSchema();
    }

    @Override
    public void setInput(LogicalOperator input, int i) {
        if ( i != 0 )
            throw new IllegalArgumentException("Resampler has a single input.");
        this.input = input;
    }

    @Override
    public int getInputCount() {
        return 1;
    }

    @Override
    public LogicalOperator getInput(int i) {
        if ( i != 0 )
            throw new IllegalArgumentException("Resampler has a single input.");
        return input;
    }

    /**
     * Gets the specified field interpolations
     * @return the field interpolations
     */
    public List<FieldInterpolation> getInterpolations() {
        return interpolations;
    }

    /**
     * Sets the field interpolations
     * @param interpolations
     */
    public void setInterpolations(List<FieldInterpolation> interpolations) {
        this.interpolations = interpolations;
    }

    /**
     * Gets the sample interval
     * @return the sample interval
     */
    public long getInterval() {
        return interval;
    }

    /**
     * Gets the reference timestamp
     * @return the reference timestamp
     */
    public Optional<Long> getReferenceTimestamp() {
        return Optional.ofNullable(referenceTimestamp);
    }
}

package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

public class SimpleInterval implements Interval<Integer, SimpleInterval> {
    private final LongRange range;
    private final int value;

    public SimpleInterval(LongRange range, int value) {
        this.range = range;
        this.value = value;
    }

    public SimpleInterval(long lowerIncl, long upperIncl, int value) {
        this(new LongRange(lowerIncl, upperIncl), value);
    }

    @Override
    public LongRange getRange() {
        return range;
    }

    @Override
    public Integer getValue() {
        return value;
    }

    public boolean overlapsWith(SimpleInterval other) {
        return overlapsWith(other.getRange());
    }

    public boolean overlapsWith(LongRange other) {
        return range.st <= other.end && range.end >= other.st;
    }

    @Override
    public SimpleInterval getUpdatedInterval(Integer newValue) {
        return new SimpleInterval(range, newValue);
    }

    @Override
    public String toString() {
        return "SimpleEntry{" +
                "range=" + range +
                ", value=" + value +
                '}';
    }

}

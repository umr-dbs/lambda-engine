package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

//import de.umr.chronicledb.common.query.range.Range;

public class LongRange implements Comparable<LongRange> {
    public final long st, end;

    public LongRange(long lower, long upper, boolean lowerInclusive, boolean upperInclusive) {
        this(lowerInclusive ? lower : lower + 1, upperInclusive ? upper : upper - 1);
    }

    public LongRange(long inclLower, long inclUpper) {
        st = inclLower;
        end = inclUpper;
    }

    public LongRange(Range<Long> longRange) {
        this(longRange.getLower(), longRange.getUpper(), longRange.isLowerInclusive(), longRange.isUpperInclusive());
    }

    public Range<Long> toRangeLong() {
        return new Range<>(st, end, true, true);
    }

    @Deprecated
    public long getExclusiveUpper() {
        return end + 1;
    }

    @Override
    public int compareTo(LongRange o) {
        final int lowerC = Long.compare(st, o.st);
        return lowerC != 0 ? lowerC : Long.compare(end, o.end);
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof LongRange) {
            LongRange o = (LongRange) obj;
            return st == o.st && end == o.end;
        }
        return false;
    }

    @Override
    public String toString() {
        return String.format("[%d, %d]", st, end);
    }
}

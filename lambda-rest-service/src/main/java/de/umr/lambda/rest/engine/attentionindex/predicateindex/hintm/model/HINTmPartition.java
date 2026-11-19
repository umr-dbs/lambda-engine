package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model;

import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.CombinedIterator;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.Interval;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.MergedIterator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.function.Predicate;

@SuppressWarnings("CommentedOutCode")
public class HINTmPartition<Value, IntervalImpl extends Interval<Value, IntervalImpl>> {

    ///////////////////////////////////////////////////////////////////////////////
    // to use the Statistics, uncomment all lines annotated with "// STATISTICS" //
    ///////////////////////////////////////////////////////////////////////////////

    // (number of Intervals in border partitions without comparisons
    //      = total number of result - (these three values except the numberOfComparisons))

    // STATISTICS
//    /**
//     * The number of Intervals that are returned after evaluating a comparison with the query interval.
//     */
//    public static long statBorderPartitionIntervalsWithComparisons;

    // STATISTICS
//    /**
//     * The number of Intervals that are returned after a single binary search for the whole partition.
//     * After that no comparisons are needed.
//     */
//    public static long statBorderPartitionIntervalsAfterBinarySearch;

    // STATISTICS
//    /**
//     * The number of Intervals that are returned from iterating over the fully contained partitions.
//     * No comparisons are needed.
//     */
//    public static long statMiddlePartitionIntervalsNoComparison;

    // STATISTICS
//    /**
//     * The number of comparisons that were evaluated within the execution of a query.
//     * To get the number of additional comparisons (comparisons with intervals that are not part of the result),
//     * subtract {@link HINTmPartition:statBorderPartitionIntervalsWithComparisons}
//     */
//    public static long statNumberOfComparisonsWhileIteratingAndFiltering;

    // STATISTICS
//    public PartitionSize getSizes() {
//        final int total = originalsIn.size() + originalsAft.size() + replicasIn.size() + replicasAft.size();
//        return new PartitionSize(
//                total,
//                originalsIn.size(),
//                originalsAft.size(),
//                replicasIn.size(),
//                replicasAft.size()
//        );
//    }

    // STATISTICS
//    public static class PartitionSize {
//        public int total, o_in, o_aft, r_in, r_aft;
//
//        public PartitionSize(int total, int o_in, int o_aft, int r_in, int r_aft) {
//            this.total = total;
//            this.o_in = o_in;
//            this.o_aft = o_aft;
//            this.r_in = r_in;
//            this.r_aft = r_aft;
//        }
//    }

    final public ArrayList<IntervalImpl> originalsIn;
    final public ArrayList<IntervalImpl> originalsAft;
    final public ArrayList<IntervalImpl> replicasIn;
    final public ArrayList<IntervalImpl> replicasAft;

    public ArrayList<IntervalImpl> getGroup(GroupType groupType) {
        switch (groupType) {
            case ORIGINALS_IN:
                return originalsIn;
            case ORIGINALS_AFT:
                return originalsAft;
            case REPLICAS_IN:
                return replicasIn;
            case REPLICAS_AFT:
                return replicasAft;
            default:
                throw new IllegalStateException("Unexpected value: " + groupType);
        }
    }

    /**
     * The number of the partition in the 1D-Grid starting with 0.
     */
    final int partitionNumber;

    public HINTmPartition(int partitionNumber) {
        this.partitionNumber = partitionNumber;

        this.originalsIn = new ArrayList<>();
        this.originalsAft = new ArrayList<>();
        this.replicasIn = new ArrayList<>();
        this.replicasAft = new ArrayList<>();
    }

    /**
     * Creates a Partition with default sizes.
     *
     * @param partitionNumber the number of this partition
     * @param groupSizes      describes the sizes of each group in this partition:
     *                        required size int[4]
     *                        (the index represents the group in this partition: 0 - 3 <=> O_in, O_aft, R_in, R_aft)
     */
    public HINTmPartition(int partitionNumber, int[] groupSizes) {
        this.partitionNumber = partitionNumber;

        this.originalsIn = new ArrayList<>(groupSizes[0]);
        this.originalsAft = new ArrayList<>(groupSizes[1]);
        this.replicasIn = new ArrayList<>(groupSizes[2]);
        this.replicasAft = new ArrayList<>(groupSizes[3]);
    }

    /**
     * Creates a Level with a default size.
     *
     * @param partitionNumber the number of this partition
     * @param groupSize       default size for every group
     */
    public HINTmPartition(int partitionNumber, int groupSize) {
        this.partitionNumber = partitionNumber;

        this.originalsIn = new ArrayList<>(groupSize);
        this.originalsAft = new ArrayList<>(groupSize);
        this.replicasIn = new ArrayList<>(groupSize);
        this.replicasAft = new ArrayList<>(groupSize);
    }

    // STATISTICS
//    public static void resetStatistics() {
//        statBorderPartitionIntervalsWithComparisons = 0;
//        statBorderPartitionIntervalsAfterBinarySearch = 0;
//        statMiddlePartitionIntervalsNoComparison = 0;
//        statNumberOfComparisonsWhileIteratingAndFiltering = 0;
//    }

    public boolean isEmpty() {
        return originalsIn.isEmpty() && originalsAft.isEmpty() && replicasIn.isEmpty() && replicasAft.isEmpty();
    }

    public int getSize() {
        return originalsIn.size() + originalsAft.size() + replicasIn.size() + replicasAft.size();
    }

    //<editor-fold desc="COMMON">
    /**
     * Uses binary search to return the position of the last interval in the given group,
     * whose start point is less than or equal to the given timestamp.
     * If the given group is empty or nothing is found, -1 is returned.
     * @param timestamp timestamp to search
     * @param group group to search in
     * @return last position within the given group or -1
     */
    public int getLastLessOrEqualPos(long timestamp, ArrayList<IntervalImpl> group) {
        if (group.isEmpty()) {
            return -1;
        } else {
            //noinspection unchecked
            int result = Collections.binarySearch(
                    group,
                    timestamp,
                    (i, qe) -> Long.compare(((IntervalImpl) i).getRange().st, timestamp)
            );

            final int size = group.size();

            // find last interval that overlaps with q
            if (result < 0) { // no same values found -> finished
                result = -(result + 1) - 1; // undo negative pos mapping
                // - 1: At this position it would be inserted
                // -> ignore the element, that is currently at this position, because it is larger
            } else {
                while (result < (size - 1) // pos -> -1 & lookahead -> limit -1
                        && group.get(result + 1).getRange().st == timestamp) {
                    result++;
                }
            }
            return result;
        }
    }

    /**
     * Uses binary search to return the position of the first interval in the given group,
     * whose start point is greater than or equal to the given timestamp.
     * If the given group is empty or nothing is found, group.size() is returned.
     * @param timestamp timestamp to search
     * @param group group to search in
     * @return last position within the given group or group.size() (invalid positive position)
     */
    public int getFirstGreaterOrEqualPos(long timestamp, ArrayList<IntervalImpl> group) {
        if (group.isEmpty()) {
            return 0;
        } else {
            //noinspection unchecked
            int result = Collections.binarySearch(
                    group,
                    timestamp,
                    (i, qe) -> Long.compare(((IntervalImpl) i).getRange().st, timestamp)
            );

            // find first interval that is during q
            if (result < 0) { // no same values found -> finished
                result = -(result + 1); // undo negative pos mapping
                // At this position it would be inserted
                // -> this element is larger -> include
            } else {
                // found some i.st's with same value -> go back till found something smaller
                while (result > 0 && group.get(result - 1).getRange().st == timestamp) {
                    result--;
                }
            }
            return result;
        }
    }
    //</editor-fold>

    //<editor-fold desc="INSERT">
    /**
     * Inserts a given interval into this partition.
     *
     * @param interval interval
     */
    public void insert(IntervalImpl interval, ArrayList<IntervalImpl> group) {
        int pos = Collections.binarySearch(group, interval);
        // always insert at front of same-interval-group
        while (pos > 0 && group.get(pos - 1).getRange().equals(interval.getRange())) {
            pos--;
        }
        group.add(getPositiveBinarySearchPos(pos), interval);
    }

    @SuppressWarnings("DuplicatedCode")
    @Deprecated
    public void insert(IntervalImpl interval, boolean isOriginal, boolean endsInside) {
        if (isOriginal) {
            if (endsInside) {
                int pos = Collections.binarySearch(originalsIn, interval);
                // always insert at front of same-interval-group
                while (pos > 0 && originalsIn.get(pos - 1).getRange().equals(interval.getRange())) {
                    pos--;
                }
                originalsIn.add(getPositiveBinarySearchPos(pos), interval);
            } else {
                int pos = Collections.binarySearch(originalsAft, interval);
                // always insert at front of same-interval-group
                while (pos > 0 && originalsAft.get(pos - 1).getRange().equals(interval.getRange())) {
                    pos--;
                }
                originalsAft.add(getPositiveBinarySearchPos(pos), interval);
            }
        } else {
            if (endsInside) {
                int pos = Collections.binarySearch(replicasIn, interval);
                // always insert at front of same-interval-group
                while (pos > 0 && replicasIn.get(pos - 1).getRange().equals(interval.getRange())) {
                    pos--;
                }
                replicasIn.add(getPositiveBinarySearchPos(pos), interval);

            } else {
                int pos = Collections.binarySearch(replicasAft, interval);
                // always insert at front of same-interval-group
                while (pos > 0 && replicasAft.get(pos - 1).getRange().equals(interval.getRange())) {
                    pos--;
                }
                replicasAft.add(getPositiveBinarySearchPos(pos), interval);
            }
        }
    }

    public boolean updateEntry(IntervalImpl newEntry, Predicate<IntervalImpl> pred, boolean isOriginal, boolean endsInside) {
        // noinspection DuplicatedCode
        final ArrayList<IntervalImpl> group;
        if (isOriginal) {
            if (endsInside) {
                group = originalsIn;
            } else {
                group = originalsAft;
            }
        } else {
            if (endsInside) {
                group = replicasIn;
            } else {
                group = replicasAft;
            }
        }

        int pos = Collections.binarySearch(group, newEntry);
        if (pos < 0)
            return false;
        // get to front of same-interval-group
        while (pos > 0 && group.get(pos - 1).getRange().equals(newEntry.getRange())) {
            pos--;
        }
        do {
            if (pred.test(group.get(pos))) {
                group.set(pos, newEntry);
                return true;
            } else  {
                pos++;
            }
        } while (pos < group.size() && group.get(pos).getRange().equals(newEntry.getRange()));
       return false;
    }

    /**
     * If an interval is not contained in the elements list, a negative position is returned representing
     * the position it should be inserted.
     *
     * @param pos position of bin search
     * @return positive fixed position
     */
    private int getPositiveBinarySearchPos(int pos) {
        return pos >= 0 ? pos : -(pos + 1);
    }
    //</editor-fold>

    //<editor-fold desc="OVERLAP">
    Iterator<IntervalImpl> overlapIncludedPartition(boolean sortedOutput) {
        final Iterator<IntervalImpl> result;
        if (sortedOutput) {
            result = new MergedIterator<>(
                    originalsIn.iterator(),
                    originalsAft.iterator()
            );
        } else {
            result = new CombinedIterator<>(
                    originalsIn.iterator(),
                    originalsAft.iterator()
            );
        }
        // STATISTICS
//        return new ActionIterator<>(result, () -> statMiddlePartitionIntervalsNoComparison++);
        return result;
    }

    Iterator<IntervalImpl> overlapComparingQSt(long q_st, GroupType groupType, boolean orderedQuery) {
        return new Iterator<>() {
            final Iterator<IntervalImpl> it = getGroup(groupType).iterator();
            IntervalImpl nextValue = null;

            {
                while (it.hasNext()) {
                    final IntervalImpl next = it.next();
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    if (q_st <= next.getRange().end) {
                        nextValue = next;
                        break;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                return nextValue != null;
            }

            @SuppressWarnings("DuplicatedCode")
            @Override
            public IntervalImpl next() {
                // STATISTICS
//                statBorderPartitionIntervalsWithComparisons++;
                final IntervalImpl result = nextValue;
                while (it.hasNext()) {
                    final IntervalImpl next = it.next();
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    if (q_st <= next.getRange().end) {
                        nextValue = next;

                        return result;
                    }
                }
                nextValue = null;
                return result;
            }
        };
    }

    @SuppressWarnings("DuplicatedCode")
    Iterator<IntervalImpl> overlapComparingQEnd(long q_end, GroupType groupType) {
        final ArrayList<IntervalImpl> group = getGroup(groupType);
        return new Iterator<>() {
            final Iterator<IntervalImpl> it = group.iterator();
            final int lastPosToInclude = getLastLessOrEqualPos(q_end, group);
            int currentPos = 0;

            @Override
            public boolean hasNext() {
                return currentPos <= lastPosToInclude;
            }

            @Override
            public IntervalImpl next() {
                // STATISTICS
//                statBorderPartitionIntervalsAfterBinarySearch++;
                currentPos++;
                return it.next();
            }
        };
    }

    Iterator<IntervalImpl> overlapOriginalsInComparingBoth(long q_st, long q_end) {
        return new Iterator<>() {
            final Iterator<IntervalImpl> it = originalsIn.iterator();
            IntervalImpl nextValue = null;
            final int lastPosToInclude = getLastLessOrEqualPos(q_end, originalsIn); // last interval pos that may overlap
            int currentPos = 0;

            {
                while (it.hasNext() && currentPos <= lastPosToInclude) {
                    final IntervalImpl next = it.next();
                    currentPos++;
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    if (q_st <= next.getRange().end) {
                        nextValue = next;
                        break;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                return nextValue != null;
            }

            @SuppressWarnings("DuplicatedCode")
            @Override
            public IntervalImpl next() {
                // STATISTICS
//                statBorderPartitionIntervalsWithComparisons++;
                final IntervalImpl result = nextValue;
                while (currentPos <= lastPosToInclude && it.hasNext()) {
                    final IntervalImpl next = it.next();
                    currentPos++;
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    if (q_st <= next.getRange().end) {
                        nextValue = next;

                        return result;
                    }
                }
                nextValue = null;
                return result;
            }
        };
    }
    //</editor-fold>

    //<editor-fold desc="OVERLAP FLAT">
    @SuppressWarnings({"DuplicatedCode", "unchecked", "unused"})
    QueryGroup<Value, IntervalImpl> overlapFlatComparingQEnd(long q_end, GroupType groupType) {
        int lastPosToInclude;

        final ArrayList<IntervalImpl> group = getGroup(groupType);

        if (group.isEmpty()) {
            lastPosToInclude = -1;
        } else {
            lastPosToInclude = Collections.binarySearch(
                    group,
                    q_end,
                    (i, qe) -> Long.compare(((IntervalImpl) i).getRange().st, q_end)
            );

            final int size = group.size();

            // find last interval that overlaps with q
            if (lastPosToInclude < -0) { // no same values found -> finished
                lastPosToInclude = -(lastPosToInclude + 1) - 1; // undo negative pos mapping
                // - 1: At this position it would be inserted
                // -> ignore the element, that is currently at this position, because it is larger
            } else {
                while (lastPosToInclude < (size - 2) // pos -> -1 & lookahead -> limit -1
                        && group.get(lastPosToInclude + 1).getRange().st == q_end) {
                    lastPosToInclude++;
                }
            }
        }

        return new QueryGroup<>(group, 0, lastPosToInclude, GroupComparisonType.DONT_COMPARE);
    }

    QueryGroup<Value, IntervalImpl> overlapFlatComparingQSt(long q_st, GroupType groupType) {
        int startPos = 0;

        final ArrayList<IntervalImpl> group = getGroup(groupType);

        for (IntervalImpl interval : group) {
            if (q_st <= interval.getRange().end) {
                break;
            }
            startPos++;
        }
        return new QueryGroup<>(group, startPos, group.size() - 1, GroupComparisonType.COMPARE_END);
    }

    @SuppressWarnings({"DuplicatedCode", "unchecked", "unused", "SameParameterValue"})
    QueryGroup<Value, IntervalImpl> overlapFlatComparingBoth(long q_st, long q_end, GroupType groupType) {
        int currentPos = 0;
        int lastPosToInclude = 0;

        final ArrayList<IntervalImpl> group = getGroup(groupType);

        if (group.isEmpty()) {
            lastPosToInclude = -1;
        } else {
            lastPosToInclude = Collections.binarySearch(
                    group,
                    q_end,
                    (i, qe) -> Long.compare(((IntervalImpl) i).getRange().st, q_end)
            );

            final int size = group.size();

            // find last interval that overlaps with q
            if (lastPosToInclude < -0) { // no same values found -> finished
                lastPosToInclude = -(lastPosToInclude + 1) - 1; // undo negative pos mapping
                // - 1: At this position it would be inserted
                // -> ignore the element, that is currently at this position, because it is larger
            } else {
                while (lastPosToInclude < (size - 2) // pos -> -1 & lookahead -> limit -1
                        && group.get(lastPosToInclude + 1).getRange().st == q_end) {
                    lastPosToInclude++;
                }
            }
        }


        final Iterator<IntervalImpl> it = group.iterator();
        while (it.hasNext() && currentPos <= lastPosToInclude) {
            final IntervalImpl next = it.next();
            if (q_st <= next.getRange().end && next.getRange().st <= q_end) {
                break;
            }
            currentPos++;
        }

        return new QueryGroup<>(group, currentPos, lastPosToInclude, GroupComparisonType.COMPARE_BOTH);
    }
    //</editor-fold>

    //<editor-fold desc="DURING">
    Iterator<IntervalImpl> duringComparingQSt(long q_st, GroupType groupType) {
        final ArrayList<IntervalImpl> group = getGroup(groupType);
        return new Iterator<>() {
            int currentPos = getFirstGreaterOrEqualPos(q_st, group);
            final int size = group.size();

            @Override
            public boolean hasNext() {
                return currentPos < size;
            }

            @Override
            public IntervalImpl next() {
                // STATISTICS
//                statBorderPartitionIntervalsAfterBinarySearch++;
                return group.get(currentPos++);
            }
        };
    }

    Iterator<IntervalImpl> duringComparingQEnd(long q_end, GroupType groupType) {
        final ArrayList<IntervalImpl> group = getGroup(groupType);
        return new Iterator<>() {
            final Iterator<IntervalImpl> it = group.iterator();
            IntervalImpl nextValue = null;
            final int lastPosToInclude = getLastLessOrEqualPos(q_end, group);
            int currentPos = 0;

            {
                while (it.hasNext() && currentPos <= lastPosToInclude) {
                    final IntervalImpl next = it.next();
                    currentPos++;
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    if (next.getRange().end <= q_end) {
                        nextValue = next;
                        break;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                return nextValue != null;
            }

            @Override
            public IntervalImpl next() {
                // STATISTICS
//                statBorderPartitionIntervalsWithComparisons++;
                final IntervalImpl result = nextValue;
                while (it.hasNext() && currentPos <= lastPosToInclude) {
                    final IntervalImpl next = it.next();
                    currentPos++;
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    if (next.getRange().end <= q_end) {
                        nextValue = next;

                        return result;
                    }
                }
                nextValue = null;
                return result;
            }
        };
    }

    Iterator<IntervalImpl> duringComparingBoth(long q_st, long q_end, GroupType groupType) {
        final ArrayList<IntervalImpl> group = getGroup(groupType);
        return new Iterator<>() {
            IntervalImpl nextValue = null;
            int currentPos = getFirstGreaterOrEqualPos(q_st, group); // first interval pos that may be during q
            final int lastPosToInclude = getLastLessOrEqualPos(q_end, group);

            {
                while (currentPos <= lastPosToInclude) {
                    final IntervalImpl next = group.get(currentPos);
                    currentPos++;
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    // i.st already compared with binary search
                    if (next.getRange().end <= q_end) {
                        nextValue = next;
                        break;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                return nextValue != null;
            }

            @Override
            public IntervalImpl next() {
                // STATISTICS
//                statBorderPartitionIntervalsWithComparisons++;
                final IntervalImpl result = nextValue;
                while (currentPos <= lastPosToInclude) {
                    final IntervalImpl next = group.get(currentPos);
                    currentPos++;
                    // STATISTICS
//                    statNumberOfComparisonsWhileIteratingAndFiltering++;
                    // i.st already compared with binary search
                    if (next.getRange().end <= q_end) {
                        nextValue = next;
                        return result;
                    }
                }
                nextValue = null;
                return result;
            }
        };
    }

    Iterator<IntervalImpl> duringIncludedPartition(long q_end, boolean sortedOutput) {
        final Iterator<IntervalImpl> result;
        if (sortedOutput) {
            result = new MergedIterator<>(
                    originalsIn.iterator(),
                    duringComparingQEnd(q_end, GroupType.ORIGINALS_AFT)
            );
        } else {
            result = new CombinedIterator<>(
                    originalsIn.iterator(),
                    duringComparingQEnd(q_end, GroupType.ORIGINALS_AFT)
            );
        }
        // STATISTICS
//        return new ActionIterator<>(result, () -> statMiddlePartitionIntervalsNoComparison++);
        return result;
    }
    //</editor-fold>

    //<editor-fold desc="CONTAINS">
    @SuppressWarnings("DuplicatedCode")
    Iterator<IntervalImpl> containsComparingQSt(long q_st, GroupType groupType) { // i_st <= q_st
        final ArrayList<IntervalImpl> group = getGroup(groupType);
        return new Iterator<>() {
            final Iterator<IntervalImpl> it = group.iterator();
            final int lastPos = getLastLessOrEqualPos(q_st, group);
            int currentPos = 0;

            @Override
            public boolean hasNext() {
                return currentPos <= lastPos;
            }

            @Override
            public IntervalImpl next() {
                currentPos++;
                return it.next();
            }
        };
    }

    Iterator<IntervalImpl> containsComparingQEnd(long q_end, GroupType groupType, boolean orderedQuery) { // q_end <= i_end
        final ArrayList<IntervalImpl> group = getGroup(groupType);
        return new Iterator<>() {
            final Iterator<IntervalImpl> it = group.iterator();
            IntervalImpl nextValue = null;

            {
                while (it.hasNext()) {
                    final IntervalImpl next = it.next();
                    if (q_end <= next.getRange().end) {
                        nextValue = next;
                        break;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                return nextValue != null;
            }

            @SuppressWarnings("DuplicatedCode")
            @Override
            public IntervalImpl next() {
                final IntervalImpl result = nextValue;
                while (it.hasNext()) {
                    final IntervalImpl next = it.next();
                    if (q_end <= next.getRange().end) {
                        nextValue = next;
                        return result;
                    }
                }
                nextValue = null;
                return result;
            }
        };
    }

    Iterator<IntervalImpl> containsComparingBoth(long q_st, long q_end, GroupType groupType) { // i_st <= q_st and q_end <= i_end
        final ArrayList<IntervalImpl> group = getGroup(groupType);
        return new Iterator<>() {
            final Iterator<IntervalImpl> it = group.iterator();
            IntervalImpl nextValue = null;
            int currentPos = 0;
            final int lastPosToInclude = getLastLessOrEqualPos(q_st, group);

            {
                while (it.hasNext() && currentPos <= lastPosToInclude) {
                    final IntervalImpl next = it.next();
                    currentPos++;
                    if (q_end <= next.getRange().end) {
                        nextValue = next;
                        break;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                return nextValue != null;
            }

            @SuppressWarnings("DuplicatedCode")
            @Override
            public IntervalImpl next() {
                final IntervalImpl result = nextValue;
                while (it.hasNext() && currentPos <= lastPosToInclude) {
                    final IntervalImpl next = it.next();
                    currentPos++;
                    if (q_end <= next.getRange().end) {
                        nextValue = next;
                        return result;
                    }
                }
                nextValue = null;
                return result;
            }
        };
    }
    //</editor-fold>

    @Override
    public String toString() {
        return "HINTmPartition{" +
                "partitionNumber=" + partitionNumber +
                ", O_in=" + originalsIn.size() +
                ", O_aft=" + originalsAft.size() +
                ", R_in=" + replicasIn.size() +
                ", R_aft=" + replicasAft.size() +
                '}';
    }

    public enum GroupType {
        ORIGINALS_IN, ORIGINALS_AFT, REPLICAS_IN, REPLICAS_AFT
    }
}

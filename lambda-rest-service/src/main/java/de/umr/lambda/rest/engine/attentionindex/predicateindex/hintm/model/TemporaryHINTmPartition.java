package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model;

//import de.umr.chronicledb.index.Interval;

import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.Interval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.function.Predicate;

public class TemporaryHINTmPartition<Value, IntervalImpl extends Interval<Value, IntervalImpl>> extends HINTmPartition<Value, IntervalImpl> {

    public TemporaryHINTmPartition(int partitionNumber) {
        super(partitionNumber);
    }

    /**
     * Creates a Level with a default size.
     *
     * @param partitionNumber the number of this partition
     * @param groupSize       default size for every group
     */
    public TemporaryHINTmPartition(int partitionNumber, int groupSize) {
        super(partitionNumber, groupSize);
    }

    @Override
    public boolean updateEntry(IntervalImpl newEntry, Predicate<IntervalImpl> pred, boolean isOriginal, boolean endsInside) {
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
        group.sort(Comparator.naturalOrder());
        return super.updateEntry(newEntry, pred, isOriginal, endsInside);
    }

    //<editor-fold desc="OVERLAP">
    @Override
    Iterator<IntervalImpl> overlapIncludedPartition(boolean sortedOutput) {
        if (sortedOutput) {
            originalsIn.sort(Comparator.naturalOrder());
            originalsAft.sort(Comparator.naturalOrder());
        }
        return super.overlapIncludedPartition(sortedOutput);
    }

    @Override
    Iterator<IntervalImpl> overlapComparingQSt(long q_st, GroupType groupType, boolean orderedQuery) {
        if (orderedQuery) {
            getGroup(groupType).sort(Comparator.naturalOrder());
        }
        return super.overlapComparingQSt(q_st, groupType, orderedQuery);

    }

    @Override
    Iterator<IntervalImpl> overlapComparingQEnd(long q_end, GroupType groupType) {
        getGroup(groupType).sort(Comparator.naturalOrder());
        return super.overlapComparingQEnd(q_end, groupType);
    }

    @Override
    Iterator<IntervalImpl> overlapOriginalsInComparingBoth(long q_st, long q_end) {
        originalsIn.sort(Comparator.naturalOrder());
        return super.overlapOriginalsInComparingBoth(q_st, q_end);
    }
    //</editor-fold>

    //<editor-fold desc="DURING">
    @Override
    Iterator<IntervalImpl> duringComparingQSt(long q_st, GroupType groupType) {
        getGroup(groupType).sort(Comparator.naturalOrder());
        return super.duringComparingQSt(q_st, groupType);
    }

    @Override
    Iterator<IntervalImpl> duringComparingQEnd(long q_end, GroupType groupType) {
        getGroup(groupType).sort(Comparator.naturalOrder());
        return super.duringComparingQEnd(q_end, groupType);
    }

    @Override
    Iterator<IntervalImpl> duringComparingBoth(long q_st, long q_end, GroupType groupType) {
        getGroup(groupType).sort(Comparator.naturalOrder());
        return super.duringComparingBoth(q_st, q_end, groupType);
    }

    @Override
    Iterator<IntervalImpl> duringIncludedPartition(long q_end, boolean sortedOutput) {
        if (sortedOutput) {
            originalsIn.sort(Comparator.naturalOrder());
        }
        return super.duringIncludedPartition(q_end, sortedOutput);
    }
    //</editor-fold>

    //<editor-fold desc="CONTAINS">
    @SuppressWarnings("DuplicatedCode")
    @Override
    Iterator<IntervalImpl> containsComparingQSt(long q_st, GroupType groupType) { // i_st <= q_st
        getGroup(groupType).sort(Comparator.naturalOrder());
        return super.containsComparingQSt(q_st, groupType);
    }

    @Override
    Iterator<IntervalImpl> containsComparingQEnd(long q_end, GroupType groupType, boolean orderedQuery) { // q_end <= i_end
        if (orderedQuery)
            getGroup(groupType).sort(Comparator.naturalOrder());
        return super.containsComparingQEnd(q_end, groupType, orderedQuery);
    }

    @Override
    Iterator<IntervalImpl> containsComparingBoth(long q_st, long q_end, GroupType groupType) { // i_st <= q_st and q_end <= i_end
        getGroup(groupType).sort(Comparator.naturalOrder());
        return super.containsComparingBoth(q_st, q_end, groupType);
    }
    //</editor-fold>
}

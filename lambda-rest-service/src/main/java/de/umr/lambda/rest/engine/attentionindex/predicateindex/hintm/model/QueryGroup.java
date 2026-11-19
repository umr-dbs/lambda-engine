package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model;

import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.Interval;

import java.util.ArrayList;

public class QueryGroup<Value, IntervalImpl extends Interval<Value, IntervalImpl>> {

    private final ArrayList<IntervalImpl> group;
    private final int startAt;
    private final int endAt;
    private final GroupComparisonType groupType;


    public QueryGroup(ArrayList<IntervalImpl> group, int startAt, int endAt, GroupComparisonType groupType) {
        this.group = group;
        this.startAt = startAt;
        this.endAt = endAt;
        this.groupType = groupType;
    }

    public ArrayList<IntervalImpl> getGroup() {
        return group;
    }

    public int getStartAt() {
        return startAt;
    }

    public int getEndAt() {
        return endAt;
    }

    public GroupComparisonType getGroupType() {
        return groupType;
    }

    public boolean isEmpty(){
        return group.isEmpty() || startAt > endAt;
    }

    @Override
    public String toString() {
        return "QueryPartition{" +
                "groupSize=" + group.size() +
                ", startAt=" + startAt +
                ", endAt=" + endAt +
                ", groupComparisonType=" + groupType +
                '}';
    }
}

package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model;

//import de.umr.chronicledb.index.Interval;
//import de.umr.chronicledb.index.LongRange;

import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.Interval;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.LongRange;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class QueryGroupsIterator<V, E> implements Iterator<E> {

    private final ArrayList[] sources;
    private final int[] startPointer;
    private final int[] endPointer;
    private int size;
    private int outerPointer = 0;
    private int innerPointer = 0;
    private final GroupComparisonType[] types;
    private final LongRange range;

    private static final Random random = new Random(1412);

    public QueryGroupsIterator(List<QueryGroup> queryGroups, LongRange range) {
        this.sources = new ArrayList[queryGroups.size()];
        this.startPointer = new int[queryGroups.size()];
        this.endPointer = new int[queryGroups.size()];
        this.types = new GroupComparisonType[queryGroups.size()];

        for (int i = 0; i < queryGroups.size(); i++) {
            this.sources[i] = queryGroups.get(i).getGroup();
            this.startPointer[i] = queryGroups.get(i).getStartAt();
            this.endPointer[i] = queryGroups.get(i).getEndAt();
            this.types[i] = queryGroups.get(i).getGroupType();
        }

        this.range = range;
        this.size = sources.length;
        if(size > 0) {
            while (sources[outerPointer].isEmpty())
                outerPointer++;
        }
    }

    public QueryGroupsIterator(ArrayList[] sources, int[] startPointer, int[] endPointer, LongRange range) {
        this.types = new GroupComparisonType[sources.length];
        for (int i = 0; i < sources.length; i++) {
            double rand = random.nextDouble();
            if(rand < 0.5)
                this.types[i] = GroupComparisonType.DONT_COMPARE;
            else if(rand < 1)
                this.types[i] = GroupComparisonType.COMPARE_START;
            else
                this.types[i] = GroupComparisonType.COMPARE_BOTH;

        }
        this.sources = sources;
        this.startPointer = startPointer;
        this.endPointer = endPointer;
        this.range = range;
        this.size = sources.length;
        if(size > 0) {
            while (sources[outerPointer].isEmpty())
                outerPointer++;
        }
    }

    public void trimEnd(){
        for (int i = size-1; i >= 0; i--) {
            final GroupComparisonType groupComparisonType = types[i];
            final ArrayList source = sources[i];
            for (int j = endPointer[i]; j >= startPointer[i]; j--) {
                switch (groupComparisonType){
                    case DONT_COMPARE:
                    case COMPARE_START:
                        return;
                    case COMPARE_END: {
                        Interval interval = (Interval) source.get(j);
                        if (range.st <= interval.getRange().end)
                            return;
                        else {
                            endPointer[i] -= 1;
                        }
                    }
                    case COMPARE_BOTH:{
                        Interval interval = (Interval) source.get(j);
                        if(range.st <= interval.getRange().end && interval.getRange().st <= range.end)
                            return;
                        else
                            endPointer[i] -= 1;
                    }
                }
            }
            if(endPointer[i] < startPointer[i]){
                size--;
            }
        }
    }

    @Override
    public boolean hasNext() {
        return outerPointer != size;
    }

    @Override
    public E next() {
        final ArrayList nextSource = sources[outerPointer];
        final int nextPointer = innerPointer;
        final GroupComparisonType groupType = types[outerPointer];
        innerPointer = nextPointer + 1;
        if(innerPointer > endPointer[outerPointer]){
            outerPointer = outerPointer + 1;
            if(outerPointer != size)
                innerPointer = startPointer[outerPointer];
        }
        switch (groupType) {
            case DONT_COMPARE:
            case COMPARE_START:
                return (E) nextSource.get(nextPointer);
            case COMPARE_END: {
                Interval interval = (Interval) nextSource.get(nextPointer);
                if (range.st <= interval.getRange().end)
                    return (E) interval;
                else
                    return next();
            }
            case COMPARE_BOTH:{
                Interval interval = (Interval) nextSource.get(nextPointer);
                if(range.st <= interval.getRange().end && interval.getRange().st <= range.end)
                    return (E) interval;
                else
                    return next();
            }
        }
        return (E) nextSource.get(nextPointer);
    }

    public int getSize() {
        return size;
    }
}

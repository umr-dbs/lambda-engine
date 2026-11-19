package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.base.AbstractHINTm;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model.HINTmPartition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.function.Predicate;

public class HINTm<Value, IntervalImpl extends Interval<Value, IntervalImpl>>
        extends AbstractHINTm<Value, IntervalImpl> {

    public final TemporaryHINTm<Value, IntervalImpl> tmpHINT;

    public HINTm(HINTmConfig config) {
        super(config);
        tmpHINT = new TemporaryHINTm<>(config);
    }

    public HINTm(HINTmConfig config, int[][][] groupSizes) {
        super(config, groupSizes);
        tmpHINT = new TemporaryHINTm<>(config);
    }

    @SuppressWarnings("DuplicatedCode")
    @Override
    public void insert(Interval<Value, IntervalImpl> interval, boolean isOriginalHINT) {
        //noinspection unchecked
        final IntervalImpl i = (IntervalImpl) interval;

        int l = m;
        int a = i.getRange().st < lowerBound ? 0 : prefix(m, f.apply(i.getRange().st));
        int b = i.getRange().end > upperBound ? maxB : prefix(m, f.apply(i.getRange().end));
        boolean isOriginal = isOriginalHINT;
        boolean lastPartitionFound = false; // nur updaten, falls a != b, sonst sind wir eh fertig...

        while (l >= 0 && a <= b) {
            if (a % 2 == 1) {
                // wenn Startpartition rechtes Kind ist
                // Partition updaten
                final boolean endsInside = a == b && !lastPartitionFound;
                final HINTmPartition<Value, IntervalImpl> partition = tmpHINT.levels[l].partitions[a];
                if (isOriginal) { // original
                    if (endsInside) {
                        partition.originalsIn.add(i);
                        if (partition.originalsIn.size() >= batchSize) {
                            handleTmpOverflow(partition.originalsIn, levels[l].partitions[a].originalsIn);
                        }
                    } else {
                        partition.originalsAft.add(i);
                        if (partition.originalsAft.size() >= batchSize) {
                            handleTmpOverflow(partition.originalsAft, levels[l].partitions[a].originalsAft);
                        }
                    }
                    isOriginal = false;
                } else { // nicht original
                    if (endsInside) {
                        partition.replicasIn.add(i);
                        if (partition.replicasIn.size() >= batchSize) {
                            handleTmpOverflow(partition.replicasIn, levels[l].partitions[a].replicasIn);
                        }
                    } else {
                        partition.replicasAft.add(i);
                        if (partition.replicasAft.size() >= batchSize) {
                            handleTmpOverflow(partition.replicasAft, levels[l].partitions[a].replicasAft);
                        }
                    }
                }
                a++;
            }
            if (b % 2 == 0) {
                // wenn Endpartition linkes Kind ist
                // Partition updaten
                final boolean endsInside = !lastPartitionFound;
                final HINTmPartition<Value, IntervalImpl> partition = tmpHINT.levels[l].partitions[b];
                if (isOriginal && b == a) { // original
                    if (endsInside) {
                        partition.originalsIn.add(i);
                        if (partition.originalsIn.size() >= batchSize) {
                            handleTmpOverflow(partition.originalsIn, levels[l].partitions[b].originalsIn);
                        }
                    } else {
                        partition.originalsAft.add(i);
                        if (partition.originalsAft.size() >= batchSize) {
                            handleTmpOverflow(partition.originalsAft, levels[l].partitions[b].originalsAft);
                        }
                    }
                    isOriginal = false;
                } else { // nicht original
                    if (endsInside) {
                        partition.replicasIn.add(i);
                        if (partition.replicasIn.size() >= batchSize) {
                            handleTmpOverflow(partition.replicasIn, levels[l].partitions[b].replicasIn);
                        }
                        lastPartitionFound = true;
                    } else {
                        partition.replicasAft.add(i);
                        if (partition.replicasAft.size() >= batchSize) {
                            handleTmpOverflow(partition.replicasAft, levels[l].partitions[b].replicasAft);
                        }
                    }
                }
                b--;
            }
            // letztes Bit entfernen
            a >>= 1;
            b >>= 1;
            l--;
        }
    }

    public int countOverlapCandidates(LongRange originalQuery, boolean isOriginalHINT){
        return super.countOverlapCandidates(originalQuery, isOriginalHINT) + tmpHINT.countOverlapCandidates(originalQuery, isOriginalHINT);
    }

    @Override
    public Iterator<IntervalImpl> overlapOrdered(LongRange originalQuery, boolean isOriginalHINT) {
        return new MergedIterator<>(
                super.overlapOrdered(originalQuery, isOriginalHINT),
                tmpHINT.overlapOrdered(originalQuery, isOriginalHINT)
        );
    }

    @Override
    public Iterator<IntervalImpl> overlap(LongRange originalQuery, boolean isOriginalHINT) {
        return new CombinedIterator<>(
                super.overlap(originalQuery, isOriginalHINT),
                tmpHINT.overlap(originalQuery, isOriginalHINT)
        );
    }

    @Override
    public Iterator<IntervalImpl> duringOrdered(LongRange originalQuery) {
        return new MergedIterator<>(
                super.duringOrdered(originalQuery),
                tmpHINT.duringOrdered(originalQuery)
        );
    }

    @Override
    public Iterator<IntervalImpl> during(LongRange originalQuery) {
        return new CombinedIterator<>(
                super.during(originalQuery),
                tmpHINT.during(originalQuery)
        );
    }

    @Override
    public Iterator<IntervalImpl> containsOrdered(LongRange originalQuery) {
        return new MergedIterator<>(
                super.containsOrdered(originalQuery),
                tmpHINT.containsOrdered(originalQuery)
        );
    }

    @Override
    public Iterator<IntervalImpl> contains(LongRange originalQuery) {
        return new CombinedIterator<>(
                super.contains(originalQuery),
                tmpHINT.contains(originalQuery)
        );
    }

    void handleTmpOverflow(ArrayList<IntervalImpl> tmpGroup, ArrayList<IntervalImpl> hintGroup) {
        // TODO test, was besser ist
//        tmpGroup.sort(Comparator.naturalOrder());
        hintGroup.addAll(tmpGroup);
        hintGroup.sort(Comparator.naturalOrder());
        tmpGroup.clear();
    }

    @Override
    public void updateEntry(IntervalImpl newEntry, Predicate<IntervalImpl> pred, boolean isOriginalHINT) {
        //noinspection DuplicatedCode
        int l = m;
        int a = newEntry.getRange().st < lowerBound ? 0 : prefix(m, f.apply(newEntry.getRange().st));
        int b = newEntry.getRange().end > upperBound ? maxB : prefix(m, f.apply(newEntry.getRange().end));
        boolean isOriginal = isOriginalHINT;
        boolean lastPartitionFound = false; // nur updaten, falls a != b, sonst sind wir eh fertig...

        boolean everythingFound = true;

        while (l >= 0 && a <= b) {
            if (a % 2 == 1) {
                // wenn Startpartition rechtes Kind ist
                // Partition updaten
                if (isOriginal) { // original
                    everythingFound = everythingFound
                            && (levels[l].partitions[a].updateEntry(newEntry, pred, true, a == b && !lastPartitionFound)
                            || tmpHINT.levels[l].partitions[a].updateEntry(newEntry, pred, true, a == b && !lastPartitionFound));
                    a++;
                    isOriginal = false;
                } else { // nicht original
                    everythingFound = everythingFound
                            && (levels[l].partitions[a].updateEntry(newEntry, pred, false, a == b && !lastPartitionFound)
                            || tmpHINT.levels[l].partitions[a].updateEntry(newEntry, pred, false, a == b && !lastPartitionFound));
                    a++;
                }

            }
            if (b % 2 == 0) {
                // wenn Endpartition linkes Kind ist
                // Partition updaten
                if (isOriginal && b == a) { // original
                    everythingFound = everythingFound
                            && (levels[l].partitions[b--].updateEntry(newEntry, pred, true, !lastPartitionFound)
                            || tmpHINT.levels[l].partitions[b--].updateEntry(newEntry, pred, true, !lastPartitionFound));
                    isOriginal = false;
                } else { // nicht original
                    if (!lastPartitionFound) {
                        everythingFound = everythingFound
                                && (levels[l].partitions[b--].updateEntry(newEntry, pred, false, true)
                                || tmpHINT.levels[l].partitions[b--].updateEntry(newEntry, pred, false, true));
                        lastPartitionFound = true;
                    } else {
                        everythingFound = everythingFound
                                && ((levels[l].partitions[b--].updateEntry(newEntry, pred, false, false)
                                || tmpHINT.levels[l].partitions[b--].updateEntry(newEntry, pred, false, false)));
                    }
                }
            }
            // letztes Bit entfernen
            a >>= 1;
            b >>= 1;
            l--;
        }
        if (!everythingFound)
            throw new IllegalStateException("Didn't find the Interval in all partitions");
    }
}

package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model;

//import de.umr.chronicledb.index.Interval;
//import de.umr.chronicledb.index.LongRange;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.Interval;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.LongRange;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.MergedIterator;

import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;

public class TemporaryLevel<Value, IntervalImpl extends Interval<Value, IntervalImpl>> extends Level<Value, IntervalImpl>{

    public TemporaryLevel(int level) {
        super(level);
    }

    /**
     * Creates a Level with a default size.
     *
     * @param level     the level number
     * @param groupSize default size for every group
     */
    public TemporaryLevel(int level, int groupSize) {
        super(level, groupSize);
    }

    @Override
    protected HINTmPartition<Value, IntervalImpl>[] initializePartitions(int level) {
        final HINTmPartition<Value, IntervalImpl>[] partitions;
        //noinspection unchecked
        partitions = new TemporaryHINTmPartition[1 << level];
        for (int p = 0; p < (1 << level); p++) {
            partitions[p] = new TemporaryHINTmPartition<>(p);
        }
        return partitions;
    }

    @Override
    protected HINTmPartition<Value, IntervalImpl>[] initializePartitionsWithGroupSize(int level, int groupSize) {
        final HINTmPartition<Value, IntervalImpl>[] partitions;
        //noinspection unchecked
        partitions = new TemporaryHINTmPartition[1 << level];
        for (int p = 0; p < (1 << level); p++) {
            partitions[p] = new TemporaryHINTmPartition<>(p, groupSize);
        }
        return partitions;
    }

    @Override
    public Iterator<IntervalImpl> overlapSorted(LongRange query, int a, int b, boolean compA, boolean compB, boolean isOriginalHINT) {
        return new Iterator<>() {
            int currentPartitionIndex = a;
            Iterator<IntervalImpl> currentIterator;

            {
                if (isOriginalHINT) {
                    currentIterator = getFirstSortedIterator(query, a, b, compA, compB);
                } else {
                    currentPartitionIndex--;
                    currentIterator = Collections.emptyIterator();
                    hasNext(); // trigger the update of the partition
                }
            }

            @Override
            public boolean hasNext() {
                if (!currentIterator.hasNext()) {
                    do {
                        // update current iterator
                        currentPartitionIndex++;
                        if (currentPartitionIndex == b) { // letzte relevante Partition mit Vergleichen
                            final HINTmPartition<Value, IntervalImpl> partition = partitions[currentPartitionIndex];
                            // STATISTICS
//                            statNumberOfPartitionsAccessedWithQueries++;
//                            statNumberOfBorderPartitionsAccessedWithQueries++;
//                            statNumberOfGroupsAccessedWithQueries += 2;

                            if (compB) {
                                currentIterator = new MergedIterator<>(
                                        partition.overlapComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_IN),
                                        partition.overlapComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_AFT)
                                );

                            } else {
                                partition.originalsIn.sort(Comparator.naturalOrder());
                                partition.originalsAft.sort(Comparator.naturalOrder());
                                currentIterator = new MergedIterator<>(
                                        partition.originalsIn.iterator(),
                                        partition.originalsAft.iterator()
                                );
                            }
                        } else if (currentPartitionIndex < b) { // Zwischenpartition: keine Vergleiche
                            // STATISTICS
//                            statNumberOfPartitionsAccessedWithQueries++;
//                            statNumberOfIncludedPartitionsAccessedWithQueries++;
//                            statNumberOfGroupsAccessedWithQueries += 2;

                            currentIterator = partitions[currentPartitionIndex].overlapIncludedPartition(true);
                        } else {
                            return false;
                        }
                    } while (!currentIterator.hasNext());
                }
                return true;
            }

            @Override
            public IntervalImpl next() {
                return currentIterator.next();
            }

            private Iterator<IntervalImpl> getFirstSortedIterator(LongRange q, int a, int b, boolean compA, boolean compB) {
                // STATISTICS
//                statNumberOfPartitionsAccessedWithQueries++;
//                statNumberOfBorderPartitionsAccessedWithQueries++;
//                statNumberOfGroupsAccessedWithQueries += 4;

                final HINTmPartition<Value, IntervalImpl> partition = partitions[a];
                partition.replicasAft.sort(Comparator.naturalOrder());
                /* Wenn es nur eine relevante Partition gibt: alles vergleichen */
                if (a == b && compB) {
                    if (compA) {
                        return new MergedIterator<>(
                                partition.overlapOriginalsInComparingBoth(q.st, q.end),
                                partition.overlapComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                                partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.REPLICAS_IN, true),
                                partition.replicasAft.iterator()
                        );
                    } else {
                        partition.replicasIn.sort(Comparator.naturalOrder());
                        return new MergedIterator<>(
                                partition.overlapComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_IN),
                                partition.overlapComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                                partition.replicasIn.iterator(),
                                partition.replicasAft.iterator()
                        );
                    }
                }
                /* Wenn es mehrere relevante Partitionen gibt: nur Anfang vgl. */
                else if (compA) {
                    partition.originalsAft.sort(Comparator.naturalOrder());
                    return new MergedIterator<>(
                            partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.ORIGINALS_IN, true),
                            partition.originalsAft.iterator(),
                            partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.REPLICAS_IN, true),
                            partition.replicasAft.iterator()
                    );
                } else {
                    partition.originalsIn.sort(Comparator.naturalOrder());
                    partition.originalsAft.sort(Comparator.naturalOrder());
                    partition.replicasIn.sort(Comparator.naturalOrder());
                    return new MergedIterator<>(
                            partition.originalsIn.iterator(),
                            partition.originalsAft.iterator(),
                            partition.replicasIn.iterator(),
                            partition.replicasAft.iterator()
                    );
                }
            }
        };
    }

    @Override
    public Iterator<IntervalImpl> containsOrdered(LongRange query, int a, int b, boolean beforeStart, boolean afterEnd) {
        //// betrachte nur Startpartition a //// (wenn q in i enthalten, müssen alle i auch q_st enthalten)
        final HINTmPartition<Value, IntervalImpl> partition = partitions[a];

        // gibt nur eine relevante partition
        // Hinweis: endet nach Partition == endet nach Intervall
        if (a == b) {
            partition.replicasAft.sort(Comparator.naturalOrder());
            if (beforeStart) {
                partition.originalsAft.sort(Comparator.naturalOrder());
                if (afterEnd) {
                    // Partition ist auf beiden Seiten min eine Partition größer -> gar keine Vergleiche nötig
                    partition.originalsIn.sort(Comparator.naturalOrder());
                    partition.replicasIn.sort(Comparator.naturalOrder());
                    return new MergedIterator<>(
                            partition.originalsIn.iterator(),
                            partition.originalsAft.iterator(),
                            partition.replicasIn.iterator(),
                            partition.replicasAft.iterator()
                    );
                } else {
                    // keine Vergleiche für Beginn nötig, aber fürs Ende
                    return new MergedIterator<>(
                            partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_IN, true),
                            partition.originalsAft.iterator(), // gehen übers Ende hinaus -> keine Vergleiche nötig
                            partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_IN, true),
                            partition.replicasAft.iterator()   // gehen übers Ende hinaus -> keine Vergleiche nötig
                    );
                }
            } else {
                if (afterEnd) {
                    partition.replicasIn.sort(Comparator.naturalOrder());
                    // keine Vergleiche für Ende nötig, aber für den Anfang
                    return new MergedIterator<>(
                            partition.containsComparingQSt(query.st, HINTmPartition.GroupType.ORIGINALS_IN),
                            partition.containsComparingQSt(query.st, HINTmPartition.GroupType.ORIGINALS_AFT),
                            partition.replicasIn.iterator(), // fängt früher an -> keine Vergleiche nötig
                            partition.replicasAft.iterator() // fängt früher an -> keine Vergleiche nötig
                    );
                } else {
                    // für Anfang und Ende sind Vergleiche nötig
                    return new MergedIterator<>(
                            partition.containsComparingBoth(query.st, query.end, HINTmPartition.GroupType.ORIGINALS_IN),
                            // hört später auf -> nur Anfang vergleichen
                            partition.containsComparingQSt(query.st, HINTmPartition.GroupType.ORIGINALS_AFT),
                            // fängt früher an -> nur Ende vergleichen
                            partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_IN, true),
                            // fängt früher an und hört später auf -> keine Vergleiche
                            partition.replicasAft.iterator()
                    );
                }
            }
        }
        // mehrere relevante partitionen
        // Achtung: endet nach Partition != endet nach Intervall !!!
        // endet in Partition -> endet zu früh! -> nur Replicas
        else if (beforeStart) {
            // keine Vergleiche für Anfang nötig, aber fürs Ende
            return new MergedIterator<>(
                    partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_AFT, true),
                    partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_AFT, true)
            );
        } else {
            // Vergleiche für Anfang und Ende nötig
            return new MergedIterator<>(
                    partition.containsComparingBoth(query.st, query.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                    // fängt früher an -> keine Vergleiche für Anfang nötig
                    partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_AFT, true)
            );
        }
    }
}

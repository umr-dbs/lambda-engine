package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model;

//import de.umr.chronicledb.index.Interval;
//import de.umr.chronicledb.index.LongRange;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.CombinedIterator;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.Interval;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.LongRange;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.MergedIterator;

import java.util.*;

@SuppressWarnings({"CommentedOutCode", "unchecked"})
public class Level<Value, IntervalImpl extends Interval<Value, IntervalImpl>> {

    ///////////////////////////////////////////////////////////////////////////////
    // to use the Statistics, uncomment all lines annotated with "// STATISTICS" //
    ///////////////////////////////////////////////////////////////////////////////

//    // STATISTICS
//    public static long statNumberOfPartitionsAccessedWithQueries = 0;
//    public static long statNumberOfGroupsAccessedWithQueries = 0;
//    public static long statNumberOfBorderPartitionsAccessedWithQueries = 0;
//    public static long statNumberOfIncludedPartitionsAccessedWithQueries = 0;


    public final HINTmPartition<Value, IntervalImpl>[] partitions;

    public Level(int level) {
        partitions = initializePartitions(level);
    }

    protected HINTmPartition<Value, IntervalImpl>[] initializePartitions(int level) {
        final HINTmPartition<Value, IntervalImpl>[] partitions;
        //noinspection unchecked
        partitions = new HINTmPartition[1 << level];
        for (int p = 0; p < (1 << level); p++) {
            partitions[p] = new HINTmPartition<>(p);
        }
        return partitions;
    }

    /**
     * Creates a Level with default sizes.
     *
     * @param level      the level number
     * @param groupSizes describes the sizes of each group in each partition:
     *                   required size int[2^l][4] (the first index represents the partition 0 <= p <= 2^l in this
     *                   level and the second index represents the group in this partition:
     *                   0 - 3 <=> O_in, O_aft, R_in, R_aft)
     */
    public Level(int level, int[][] groupSizes) {
        //noinspection unchecked
        partitions = new HINTmPartition[1 << level];
        for (int p = 0; p < (1 << level); p++) {
            partitions[p] = new HINTmPartition<>(p, groupSizes[p]);
        }
    }

    /**
     * Creates a Level with a default size.
     *
     * @param level     the level number
     * @param groupSize default size for every group
     */
    public Level(int level, int groupSize) {
        partitions = initializePartitionsWithGroupSize(level, groupSize);
    }

    protected HINTmPartition<Value, IntervalImpl>[] initializePartitionsWithGroupSize(int level, int groupSize) {
        final HINTmPartition<Value, IntervalImpl>[] partitions;
        //noinspection unchecked
        partitions = new HINTmPartition[1 << level];
        for (int p = 0; p < (1 << level); p++) {
            partitions[p] = new HINTmPartition<>(p, groupSize);
        }
        return partitions;
    }

    // STATISTICS
//    public static void resetStatistics() {
//        statNumberOfPartitionsAccessedWithQueries = 0;
//        statNumberOfGroupsAccessedWithQueries = 0;
//        statNumberOfBorderPartitionsAccessedWithQueries = 0;
//        statNumberOfIncludedPartitionsAccessedWithQueries = 0;
//    }

    //<editor-fold desc="OVERLAP">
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
                    return new MergedIterator<>(
                            partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.ORIGINALS_IN, true),
                            partition.originalsAft.iterator(),
                            partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.REPLICAS_IN, true),
                            partition.replicasAft.iterator()
                    );
                } else {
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

    public int countOverlapCandidates(LongRange query, int a, int b, boolean compA, boolean compB, boolean isOriginalHINT){
        int result = 0;
        result += partitions[a].originalsIn.size()
                + partitions[a].originalsAft.size()
                + partitions[a].replicasIn.size()
                + partitions[a].replicasAft.size();
        for (int i = a+1; i < b; i++) {
            result += partitions[i].originalsIn.size() + partitions[i].originalsAft.size();
        }
        if (a != b) {
            result += partitions[b].originalsIn.size() + partitions[b].originalsAft.size();
        }
        return result;
    }

    public Iterator<IntervalImpl> overlap(LongRange query, int a, int b, boolean compA, boolean compB, boolean isOriginalHINT) {
        return new Iterator<>() {
            int currentPartitionIndex = a;
            Iterator<IntervalImpl> currentIterator;

            {
                if (isOriginalHINT) {
                    currentIterator = getFirstIterator(query, a, b, compA, compB);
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
                        if (currentPartitionIndex == b) { // letzte relevante Partition
                            // STATISTICS
//                            statNumberOfPartitionsAccessedWithQueries++;
//                            statNumberOfBorderPartitionsAccessedWithQueries++;
//                            statNumberOfGroupsAccessedWithQueries += 2;

                            if (compB) {
                                currentIterator = new CombinedIterator<>(
                                        partitions[b].overlapComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_IN),
                                        partitions[b].overlapComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_AFT)
                                );
                            } else {
                                currentIterator = new CombinedIterator<>(
                                        partitions[currentPartitionIndex].originalsIn.iterator(),
                                        partitions[currentPartitionIndex].originalsAft.iterator()
                                );
                            }
                        } else if (currentPartitionIndex < b) { // Zwischenpartition: keine Vergleiche
                            // STATISTICS
//                            statNumberOfPartitionsAccessedWithQueries++;
//                            statNumberOfIncludedPartitionsAccessedWithQueries++;
//                            statNumberOfGroupsAccessedWithQueries += 2;

                            currentIterator = partitions[currentPartitionIndex].overlapIncludedPartition(false);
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

            private Iterator<IntervalImpl> getFirstIterator(LongRange q, int a, int b, boolean compA, boolean compB) {
                // STATISTICS
//                statNumberOfPartitionsAccessedWithQueries++;
//                statNumberOfBorderPartitionsAccessedWithQueries++;
//                statNumberOfGroupsAccessedWithQueries += 4;

                final HINTmPartition<Value, IntervalImpl> partition = partitions[a];
                /* Wenn es nur eine relevante Partition gibt: alles vergleichen */
                if (a == b && compB) {
                    if (compA) {
                        return new CombinedIterator<>(
                                partition.overlapOriginalsInComparingBoth(q.st, q.end),
                                partition.overlapComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                                partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.REPLICAS_IN, false),
                                partition.replicasAft.iterator()
                        );
                    } else {
                        return new CombinedIterator<>(
                                partition.overlapComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_IN),
                                partition.overlapComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                                partition.replicasIn.iterator(),
                                partition.replicasAft.iterator()
                        );

                    }
                }
                /* Wenn es mehrere relevante Partitionen gibt: nur Anfang vgl. */
                else if (compA) {
                    return new CombinedIterator<>(
                            partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.ORIGINALS_IN, false),
                            partition.originalsAft.iterator(),
                            partition.overlapComparingQSt(q.st, HINTmPartition.GroupType.REPLICAS_IN, false),
//                            partition.replicasIn.stream().filter(i -> q.st <= i.getRange().end).iterator(),
                            partition.replicasAft.iterator()
                    );
                } else {
                    return new CombinedIterator<>(
                            partition.originalsIn.iterator(),
                            partition.originalsAft.iterator(),
                            partition.replicasIn.iterator(),
                            partition.replicasAft.iterator()
                    );
                }
            }
        };
    }
    //</editor-fold>

    //<editor-fold desc="OVERLAP FLAT">
    public List<QueryGroup<Value, IntervalImpl>> overlapQueryGroups(LongRange query, int a, int b, boolean compA, boolean compB) {
        List<QueryGroup<Value, IntervalImpl>> groupList =
                new ArrayList<>(overlapFlatGetFirstPartitionGroups(query, a, b, compA, compB));
        for (int i = a + 1; i < b; i++) {
            groupList.add(new QueryGroup<>(partitions[i].originalsIn, 0, partitions[i].originalsIn.size() - 1, GroupComparisonType.DONT_COMPARE));
            groupList.add(new QueryGroup<>(partitions[i].originalsAft, 0, partitions[i].originalsAft.size() - 1, GroupComparisonType.DONT_COMPARE));
        }
        if (a != b) {
            if (compB) {
                groupList.add(partitions[b].overlapFlatComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_IN));
                groupList.add(partitions[b].overlapFlatComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_AFT));
            } else {
                groupList.add(new QueryGroup<>(partitions[b].originalsIn, 0, partitions[b].originalsIn.size() - 1, GroupComparisonType.DONT_COMPARE));
                groupList.add(new QueryGroup<>(partitions[b].originalsAft, 0, partitions[b].originalsAft.size() - 1, GroupComparisonType.DONT_COMPARE));
            }
        }
        return groupList;
    }

    private List<QueryGroup<Value, IntervalImpl>> overlapFlatGetFirstPartitionGroups(LongRange q, int a, int b, boolean compA, boolean compB) {
        final HINTmPartition<Value, IntervalImpl> partition = partitions[a];
        /* Wenn es nur eine relevante Partition gibt: alles vergleichen */
        if (a == b && compB) {
            if (compA) {
                return List.of(
                        partition.overlapFlatComparingBoth(q.st, q.end, HINTmPartition.GroupType.ORIGINALS_IN),
                        partition.overlapFlatComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                        partition.overlapFlatComparingQSt(q.st, HINTmPartition.GroupType.REPLICAS_IN),
                        new QueryGroup<>(partition.replicasAft, 0, partition.replicasAft.size() - 1, GroupComparisonType.DONT_COMPARE)
                );
            } else {
                return List.of(
                        partition.overlapFlatComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_IN),
                        partition.overlapFlatComparingQEnd(q.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                        new QueryGroup<>(partition.replicasIn, 0, partition.replicasIn.size() - 1, GroupComparisonType.DONT_COMPARE),
                        new QueryGroup<>(partition.replicasAft, 0, partition.replicasAft.size() - 1, GroupComparisonType.DONT_COMPARE)
                );
            }
        }
        /* Wenn es mehrere relevante Partitionen gibt: nur Anfang vgl. */
        else if (compA) {
            return List.of(
                    partition.overlapFlatComparingQSt(q.st, HINTmPartition.GroupType.ORIGINALS_IN),
                    new QueryGroup<>(partition.originalsAft, 0, partition.originalsAft.size() - 1, GroupComparisonType.DONT_COMPARE),
                    partition.overlapFlatComparingQSt(q.st, HINTmPartition.GroupType.REPLICAS_IN),
                    new QueryGroup<>(partition.replicasAft, 0, partition.replicasAft.size() - 1, GroupComparisonType.DONT_COMPARE)
            );
        } else {
            return List.of(
                    new QueryGroup<>(partition.originalsIn, 0, partition.originalsIn.size() - 1, GroupComparisonType.DONT_COMPARE),
                    new QueryGroup<>(partition.originalsAft, 0, partition.originalsAft.size() - 1, GroupComparisonType.DONT_COMPARE),
                    new QueryGroup<>(partition.replicasIn, 0, partition.replicasIn.size() - 1, GroupComparisonType.DONT_COMPARE),
                    new QueryGroup<>(partition.replicasAft, 0, partition.replicasAft.size() - 1, GroupComparisonType.DONT_COMPARE)
            );
        }
    }
    //</editor-fold>

    //<editor-fold desc="DURING">
    public Iterator<IntervalImpl> duringSorted(LongRange query, int a, int b, boolean includeStart, boolean includeEnd) {
        return new Iterator<>() {
            int currentPartitionIndex = a;
            Iterator<IntervalImpl> currentIterator = getFirstSortedIterator(query, a, b, includeStart, includeEnd);

            @Override
            public boolean hasNext() {
                if (!currentIterator.hasNext()) {
                    do {
                        // update current iterator
                        currentPartitionIndex++;
                        if (currentPartitionIndex == b) { // letzte relevante Partition
                            if (includeEnd) {
                                currentIterator = partitions[b].duringComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_IN);
                                // Oaft nix, weil zu spät endet (letzte relevante Partition)
                            } else {
                                // nix, da alles garantiert zu groß ist
                                return false;
                            }
                        } else if (currentPartitionIndex < b) { // Zwischenpartition: keine Vergleiche
                            currentIterator = partitions[currentPartitionIndex].duringIncludedPartition(query.end, true);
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

            private Iterator<IntervalImpl> getFirstSortedIterator(LongRange q, int a, int b, boolean includeStart, boolean includeEnd) {
                final HINTmPartition<Value, IntervalImpl> partition = partitions[a];
                // gibt nur eine relevante partition
                if (a == b) {
                    if (includeStart && includeEnd) {
                        // Partition ist auf beiden seiten nicht zu groß, also kann es Ergebnisse beinhalten
                        return partition.duringComparingBoth(q.st, q.end, HINTmPartition.GroupType.ORIGINALS_IN);
                        // kein Oaft, weil später endet
                        // keine replicas, weil schon vorher starten
                    } else {
                        // nichts, weil startpartition garantiert zu groß ist
                        // keine replicas, weil schon vorher starten
                        return Collections.emptyIterator();
                    }
                }

                // mehrere relevante partitionen
                else if (includeStart) {
                    return new MergedIterator<>(
                            partition.duringComparingQSt(q.st, HINTmPartition.GroupType.ORIGINALS_IN),
                            partition.duringComparingBoth(q.st, q.end, HINTmPartition.GroupType.ORIGINALS_AFT)
                    );
                } else {
                    // nichts, weil Startpartition zu groß ist
                    return Collections.emptyIterator();
                }
            }
        };
    }

    public Iterator<IntervalImpl> during(LongRange query, int a, int b, boolean includeStart, boolean includeEnd) {
        return new Iterator<>() {
            int currentPartitionIndex = a;
            Iterator<IntervalImpl> currentIterator = getFirstIterator(query, a, b, includeStart, includeEnd);

            @Override
            public boolean hasNext() {
                if (!currentIterator.hasNext()) {
                    do {
                        // update current iterator
                        currentPartitionIndex++;
                        if (currentPartitionIndex == b) { // letzte relevante Partition
                            if (includeEnd) {
                                currentIterator = partitions[b].duringComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_IN);
                                // Oaft nix, weil zu spät endet (letzte relevante Partition)
                            } else {
                                // nix, da alles garantiert zu groß ist
                                return false;
                            }
                        } else if (currentPartitionIndex < b) { // Zwischenpartition: keine Vergleiche
                            currentIterator = partitions[currentPartitionIndex].duringIncludedPartition(query.end, false);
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

            private Iterator<IntervalImpl> getFirstIterator(LongRange q, int a, int b, boolean includeStart, boolean includeEnd) {
                final HINTmPartition<Value, IntervalImpl> partition = partitions[a];
                // gibt nur eine relevante partition
                if (a == b) {
                    if (includeStart && includeEnd) {
                        // Partition ist auf beiden seiten nicht zu groß, also kann es Ergebnisse beinhalten
                        return partition.duringComparingBoth(q.st, q.end, HINTmPartition.GroupType.ORIGINALS_IN);
                        // kein Oaft, weil später endet
                        // keine replicas, weil schon vorher starten
                    } else {
                        // nichts, weil startpartition garantiert zu groß ist
                        // keine replicas, weil schon vorher starten
                        return Collections.emptyIterator();
                    }
                }

                // mehrere relevante partitionen
                else if (includeStart) {
                    return new CombinedIterator<>(
                            partition.duringComparingQSt(q.st, HINTmPartition.GroupType.ORIGINALS_IN),
                            partition.duringComparingBoth(q.st, q.end, HINTmPartition.GroupType.ORIGINALS_AFT)
                    );
                } else {
                    // nichts, weil Startpartition zu groß ist
                    return Collections.emptyIterator();
                }
            }
        };
    }
    //</editor-fold>

    //<editor-fold desc="CONTAINS">
    public Iterator<IntervalImpl> contains(LongRange query, int a, int b, boolean beforeStart, boolean afterEnd) {
        //// betrachte nur Startpartition a //// (wenn q in i enthalten, müssen alle i auch q_st enthalten)
        final HINTmPartition<Value, IntervalImpl> partition = partitions[a];

        // gibt nur eine relevante partition
        // Hinweis: endet nach Partition == endet nach Intervall
        if (a == b) {
            if (beforeStart) {
                if (afterEnd) {
                    // Partition ist auf beiden Seiten min eine Partition größer -> gar keine Vergleiche nötig
                    return new CombinedIterator<>(
                            partition.originalsIn.iterator(),
                            partition.originalsAft.iterator(),
                            partition.replicasIn.iterator(),
                            partition.replicasAft.iterator()
                    );
                } else {
                    // keine Vergleiche für Beginn nötig, aber fürs Ende
                    return new CombinedIterator<>(
                            partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_IN, false),
                            partition.originalsAft.iterator(), // gehen übers Ende hinaus -> keine Vergleiche nötig
                            partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_IN, false),
                            partition.replicasAft.iterator()   // gehen übers Ende hinaus -> keine Vergleiche nötig
                    );
                }
            } else {
                if (afterEnd) {
                    // keine Vergleiche für Ende nötig, aber für den Anfang
                    return new CombinedIterator<>(
                            partition.containsComparingQSt(query.st, HINTmPartition.GroupType.ORIGINALS_IN),
                            partition.containsComparingQSt(query.st, HINTmPartition.GroupType.ORIGINALS_AFT),
                            partition.replicasIn.iterator(), // fängt früher an -> keine Vergleiche nötig
                            partition.replicasAft.iterator() // fängt früher an -> keine Vergleiche nötig
                    );
                } else {
                    // für Anfang und Ende sind Vergleiche nötig
                    return new CombinedIterator<>(
                            partition.containsComparingBoth(query.st, query.end, HINTmPartition.GroupType.ORIGINALS_IN),
                            // hört später auf -> nur Anfang vergleichen
                            partition.containsComparingQSt(query.st, HINTmPartition.GroupType.ORIGINALS_AFT),
                            // fängt früher an -> nur Ende vergleichen
                            partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_IN, false),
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
            return new CombinedIterator<>(
                    partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.ORIGINALS_AFT, false),
                    partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_AFT, false)
            );
        } else {
            // Vergleiche für Anfang und Ende nötig
            return new CombinedIterator<>(
                    partition.containsComparingBoth(query.st, query.end, HINTmPartition.GroupType.ORIGINALS_AFT),
                    // fängt früher an -> keine Vergleiche für Anfang nötig
                    partition.containsComparingQEnd(query.end, HINTmPartition.GroupType.REPLICAS_AFT, false)
            );
        }
    }

    public Iterator<IntervalImpl> containsOrdered(LongRange query, int a, int b, boolean beforeStart, boolean afterEnd) {
        //// betrachte nur Startpartition a //// (wenn q in i enthalten, müssen alle i auch q_st enthalten)
        final HINTmPartition<Value, IntervalImpl> partition = partitions[a];

        // gibt nur eine relevante partition
        // Hinweis: endet nach Partition == endet nach Intervall
        if (a == b) {
            if (beforeStart) {
                if (afterEnd) {
                    // Partition ist auf beiden Seiten min eine Partition größer -> gar keine Vergleiche nötig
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
    //</editor-fold>

    public boolean isEmpty() {
        return Arrays.stream(partitions).allMatch(HINTmPartition::isEmpty);
    }

    @Override
    public String toString() {
        return Arrays.toString(Arrays.stream(partitions).map(HINTmPartition::getSize).toArray());
    }
}

package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.base;

import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.*;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model.HINTmPartition;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model.Level;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model.QueryGroup;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model.QueryGroupsIterator;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@SuppressWarnings("unused")
public abstract class AbstractHINTm<Value, IntervalImpl extends Interval<Value, IntervalImpl>> {

    public final Level<Value, IntervalImpl>[] levels;
    public final int m;
    protected final int maxB;
    public final long lowerBound, upperBound;
    public final int batchSize;
    protected final MappingFunction f;

    protected AbstractHINTm(HINTmConfig config) {
        m = config.m;
        f = config.getMappingFunction();
        maxB = (1 << m) - 1;
        lowerBound = config.lowerBound;
        upperBound = config.upperBound;
        batchSize = config.batchSize;

        levels = initializeLevels();
    }

    protected Level<Value, IntervalImpl>[] initializeLevels() {
        final Level<Value, IntervalImpl>[] levels;
        //noinspection unchecked
        levels = new Level[m + 1];
        for (int l = 0; l <= m; l++) {
            levels[l] = new Level<>(l);
        }
        return levels;
    }

    /**
     * Creates a HINTm instance with default sizes.
     *
     * @param config     HINTm Config
     * @param groupSizes describes the sizes of each group in each partition:
     *                   required size int[m + 1][2^l][4] (the first index represents the level 0 <= l <= m, the
     *                   second index represents the partition 0 <= p <= 2^l in each level and the third index
     *                   represents the group in this partition: 0 - 3 <=> O_in, O_aft, R_in, R_aft)
     */
    protected AbstractHINTm(HINTmConfig config, int[][][] groupSizes) {
        m = config.m;
        f = config.getMappingFunction();
        maxB = (1 << m) - 1;
        lowerBound = config.lowerBound;
        upperBound = config.upperBound;
        batchSize = config.batchSize;

        if (!validateGroupSizes(groupSizes))
            throw new IllegalArgumentException("The given parameter does not fulfill the given size requirements!");

        //noinspection unchecked
        levels = new Level[m + 1];
        for (int l = 0; l <= m; l++) {
            levels[l] = new Level<>(l, groupSizes[l]);
        }
    }

    /**
     * Creates a HINTm instance with a single default size for each Group
     *
     * @param config    HINTm Config
     * @param groupSize default size for every group
     */
    protected AbstractHINTm(HINTmConfig config, int groupSize) {
        m = config.m;
        f = config.getMappingFunction();
        maxB = (1 << m) - 1;
        lowerBound = config.lowerBound;
        upperBound = config.upperBound;
        batchSize = config.batchSize;

        levels = initializeLevelsWithGroupSize(groupSize);
    }

    protected Level<Value, IntervalImpl>[] initializeLevelsWithGroupSize(int groupSize) {
        final Level<Value, IntervalImpl>[] levels;
        //noinspection unchecked
        levels = new Level[m + 1];
        for (int l = 0; l <= m; l++) {
            levels[l] = new Level<>(l, groupSize);
        }
        return levels;
    }

    /**
     * Checks the size of the given groupSizeArray
     *
     * @param groupSizes groupSizes {@link AbstractHINTm:AbstractHINTm}
     * @return true if the lengths are correct
     */
    private boolean validateGroupSizes(int[][][] groupSizes) {
        if (groupSizes.length != m + 1)
            return false;
        for (int l = 0; l <= m; l++) {
            if (groupSizes[l].length != (1 << l))
                return false;
            for (int p = 0; p < (1 << l); p++) {
                if (groupSizes[l][p].length != 4)
                    return false;
            }
        }
        return true;
    }

    //<editor-fold desc="INSERT">
    public abstract void insert(Interval<Value, IntervalImpl> interval, boolean isOriginalHINT);

    public abstract void updateEntry(IntervalImpl newEntry, Predicate<IntervalImpl> pred, boolean isOriginalHINT);

    @SuppressWarnings("DuplicatedCode")
    public void bulkInsert(List<IntervalImpl> intervals) {
        for (IntervalImpl i : intervals) {
            int l = m;
            int a = i.getRange().st < lowerBound ? 0 : prefix(m, f.apply(i.getRange().st));
            int b = i.getRange().end > upperBound ? maxB : prefix(m, f.apply(i.getRange().end));

            boolean isOriginal = true;
            boolean lastPartitionFound = false; // nur updaten, falls a != b, sonst sind wir eh fertig...

            while (l >= 0 && a <= b) {
                if (a % 2 == 1) {
                    // wenn Startpartition rechtes Kind ist
                    // Partition updaten
                    if (isOriginal) { // original
                        if (a == b && !lastPartitionFound) {
                            levels[l].partitions[a].originalsIn.add(i);
                        } else {
                            levels[l].partitions[a].originalsAft.add(i);
                        }
                        a++;
                        isOriginal = false;
                    } else { // nicht original
                        if (a == b && !lastPartitionFound) {
                            levels[l].partitions[a].replicasIn.add(i);
                        } else {
                            levels[l].partitions[a].replicasAft.add(i);
                        }
                        a++;
                    }

                }
                if (b % 2 == 0) {
                    // wenn Endpartition linkes Kind ist
                    // Partition updaten
                    if (isOriginal && b == a) { // original
                        if (!lastPartitionFound) {
                            levels[l].partitions[b--].originalsIn.add(i);
                        } else {
                            levels[l].partitions[b--].originalsAft.add(i);
                        }
                        isOriginal = false;
                    } else { // nicht original
                        if (!lastPartitionFound) {
                            levels[l].partitions[b--].replicasIn.add(i);
                            lastPartitionFound = true;
                        } else {
                            levels[l].partitions[b--].replicasAft.add(i);
                        }
                    }
                }
                // letztes Bit entfernen
                a >>= 1;
                b >>= 1;
                l--;
            }
        }
        for (final Level<Value, IntervalImpl> level : levels) {
            for (final HINTmPartition<Value, IntervalImpl> partition : level.partitions) {
                partition.originalsIn.sort(Comparator.naturalOrder());
                partition.originalsAft.sort(Comparator.naturalOrder());
                partition.replicasIn.sort(Comparator.naturalOrder());
                partition.replicasAft.sort(Comparator.naturalOrder());
            }
        }
    }
    //</editor-fold>

    //<editor-fold desc="OVERLAP">
    public Iterator<IntervalImpl> overlapOrdered(LongRange originalQuery, boolean isOriginalHINT) {
        //noinspection DuplicatedCode, unchecked
        final Iterator<IntervalImpl>[] levelIterators = new Iterator[m + 1];
        boolean compA = true;
        boolean compB = true;

        int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
        int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));

        for (int l = m; l >= 0; l--, a >>= 1, b >>= 1) {
            levelIterators[l] = levels[l].overlapSorted(
                    originalQuery,
                    a,
                    b,
                    compA,
                    compB,
                    isOriginalHINT
            );
            if (a % 2 == 0) { // Test, ob P_{l,a} linkes Kind
                compA = false;
            }
            if (b % 2 == 1) { // Test, ob P_{l,b} rechtes Kind
                compB = false;
            }
        }

        return new MergedIterator<>(levelIterators);
    }

    public int countOverlapCandidates(LongRange originalQuery, boolean isOriginalHINT){
        int result = 0;
        int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
        int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));
        boolean compA = true;
        boolean compB = true;
        int l = m;
        result += levels[l].countOverlapCandidates(originalQuery, a, b, compA, compB, isOriginalHINT);
        while(l > 0){
            if (a % 2 == 0) { // Test, ob P_{l,a} linkes Kind
                compA = false;
            }
            if (b % 2 == 1) { // Test, ob P_{l,b} rechtes Kind
                compB = false;
            }

            l--;

            a >>= 1; // Position der ersten relevanten Partition
            b >>= 1;
            result += levels[l].countOverlapCandidates(originalQuery, a, b, compA, compB, isOriginalHINT);
        }
        return result;
    }

    public Iterator<IntervalImpl> overlap(LongRange originalQuery, boolean isOriginalHINT) {
        return new Iterator<>() {
            int l = m;

            int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
            int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));
            Iterator<IntervalImpl> levelIterator = levels[l].overlap(
                    originalQuery,
                    a,
                    b,
                    true,
                    true,
                    isOriginalHINT
            );
            boolean compA = true;
            boolean compB = true;
            IntervalImpl nextValue;

            // initialize next Value
            {
                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else {
                    if (l > 0) {
                        nextLevel();
                    } else {
                        nextValue = null;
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

                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else if (l > 0) {
                    nextLevel();
                } else {
                    nextValue = null;
                }

                return result;
            }

            private void nextLevel() {
                if (a % 2 == 0) { // Test, ob P_{l,a} linkes Kind
                    compA = false;
                }
                if (b % 2 == 1) { // Test, ob P_{l,b} rechtes Kind
                    compB = false;
                }

                l--;

                a >>= 1; // Position der ersten relevanten Partition
                b >>= 1;

                levelIterator = levels[l].overlap(
                        originalQuery,
                        a,
                        b,
                        compA,
                        compB,
                        isOriginalHINT
                );

                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else {
                    if (l > 0) {
                        nextLevel();
                    } else {
                        nextValue = null;
                    }
                }
            }
        };
    }
    //</editor-fold>

    //<editor-fold desc="OVERLAP FLAT">
    @SuppressWarnings({"unused", "rawtypes", "unchecked"})
    public Iterator<IntervalImpl> overlapFlat(LongRange originalQuery) {
        int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
        int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));

        int[] aPrefixes = new int[m + 1];
        int[] bPrefixes = new int[m + 1];
        boolean[] levelCompA = new boolean[m + 1];
        boolean[] levelCompB = new boolean[m + 1];

        aPrefixes[m] = a;
        bPrefixes[m] = b;
        levelCompA[m] = true;
        levelCompB[m] = true;

        for (int i = m - 1; i >= 0; i--) {
            levelCompA[i] = a % 2 == 1 && levelCompA[i + 1];
            levelCompB[i] = b % 2 == 0 && levelCompB[i + 1];
            a >>= 1;
            b >>= 1;
            aPrefixes[i] = a;
            bPrefixes[i] = b;
        }

        List<QueryGroup> groupList = new ArrayList<>();

        for (int i = m; i >= 0; i--) {
            List<QueryGroup<Value, IntervalImpl>> levelQueryGroups = levels[i].overlapQueryGroups(
                    originalQuery,
                    aPrefixes[i],
                    bPrefixes[i],
                    levelCompA[i],
                    levelCompB[i]
            );
            groupList.addAll(levelQueryGroups);
        }

        List<QueryGroup> nonEmptyGroupList = new ArrayList<>();
        for (QueryGroup group : groupList) {
            if (!group.isEmpty())
                nonEmptyGroupList.add(group);
        }
        QueryGroupsIterator iterator = new QueryGroupsIterator<>(nonEmptyGroupList, originalQuery);
        iterator.trimEnd();
        return iterator;
    }
    //</editor-fold>

    //<editor-fold desc="DURING">
    public Iterator<IntervalImpl> during(LongRange originalQuery) {
        return new Iterator<>() {
            int l = m;

            int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
            int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));
            Iterator<IntervalImpl> levelIterator = levels[l].during(
                    originalQuery,
                    a,
                    b,
                    true,
                    true
            );
            boolean includeStart = true;
            boolean includeEnd = true;
            IntervalImpl nextValue;

            // initialize next Value
            {
                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else {
                    if (l > 0) {
                        nextLevel();
                    } else {
                        nextValue = null;
                    }
                }
            }

            @Override
            public boolean hasNext() {
                return nextValue != null;
            }

            @Override
            public IntervalImpl next() {
                final IntervalImpl result = nextValue;

                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else if (l > 0) {
                    nextLevel();
                } else {
                    nextValue = null;
                }

                return result;
            }

            private void nextLevel() {
                if (a % 2 == 1) { // Startpartition ist rechtes Kind -> im nächsten durchlauf garantiert zu groß
                    includeStart = false;
                }
                if (b % 2 == 0) { // Endpartition ist linkes Kind -> im nächsten durchlauf garantiert zu groß
                    includeEnd = false;
                }

                l--;

                a >>= 1; // Position der ersten relevanten Partition
                b >>= 1;

                levelIterator = levels[l].during(
                        originalQuery,
                        a,
                        b,
                        includeStart,
                        includeEnd
                );

                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else {
                    if (l > 0) {
                        nextLevel();
                    } else {
                        nextValue = null;
                    }
                }
            }
        };
    }

    public Iterator<IntervalImpl> duringOrdered(LongRange originalQuery) {
        //noinspection DuplicatedCode, unchecked
        final Iterator<IntervalImpl>[] levelIterators = new Iterator[m + 1];
        boolean includeStart = true;
        boolean includeEnd = true;

        int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
        int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));

        for (int l = m; l >= 0; l--, a >>= 1, b >>= 1) {
            levelIterators[l] = levels[l].duringSorted(
                    originalQuery,
                    a,
                    b,
                    includeStart,
                    includeEnd
            );
            if (a % 2 == 1) { // Startpartition ist rechtes Kind -> im nächsten durchlauf garantiert zu groß
                includeStart = false;
            }
            if (b % 2 == 0) { // Endpartition ist linkes Kind -> im nächsten durchlauf garantiert zu groß
                includeEnd = false;
            }
        }
        return new MergedIterator<>(levelIterators);
    }
    //</editor-fold>

    //<editor-fold desc="CONTAINS">
    public Iterator<IntervalImpl> contains(LongRange originalQuery) {
        return new Iterator<>() {
            int l = m;
            int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
            int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));
            Iterator<IntervalImpl> levelIterator = levels[l].contains(
                    originalQuery,
                    a,
                    b,
                    false,
                    false
            );
            boolean beforeStart = false;
            boolean afterEnd = false;
            IntervalImpl nextValue;

            // initialize next Value
            {
                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else {
                    if (l > 0) {
                        nextLevel();
                    } else {
                        nextValue = null;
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

                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else if (l > 0) {
                    nextLevel();
                } else {
                    nextValue = null;
                }

                return result;
            }

            private void nextLevel() {
                if (a % 2 == 1) {
                    // Startpartition ist rechtes Kind → im nächsten durchlauf starten alle Intervalle garantiert vor q
                    beforeStart = true;
                }
                if (b % 2 == 0) {
                    // Endpartition ist linkes Kind → im nächsten Durchlauf enden alle Intervalle garantiert hinter q
                    afterEnd = true;
                }

                l--;

                a >>= 1; // Position der ersten relevanten Partition
                b >>= 1;

                levelIterator = levels[l].contains(
                        originalQuery,
                        a,
                        b,
                        beforeStart,
                        afterEnd
                );

                if (levelIterator.hasNext()) {
                    nextValue = levelIterator.next();
                } else {
                    if (l > 0) {
                        nextLevel();
                    } else {
                        nextValue = null;
                    }
                }
            }
        };
    }

    public Iterator<IntervalImpl> containsOrdered(LongRange originalQuery) {
        //noinspection DuplicatedCode, unchecked
        final Iterator<IntervalImpl>[] levelIterators = new Iterator[m + 1];
        boolean beforeStart = false;
        boolean afterEnd = false;

        int a = originalQuery.st < lowerBound ? 0 : prefix(m, f.apply(originalQuery.st));
        int b = originalQuery.end > upperBound ? maxB : prefix(m, f.apply(originalQuery.end));

        for (int l = m; l >= 0; l--, a >>= 1, b >>= 1) {
            levelIterators[l] = levels[l].containsOrdered(
                    originalQuery,
                    a,
                    b,
                    beforeStart,
                    afterEnd
            );

            if (a % 2 == 1) {
                // Startpartition ist rechtes Kind → im nächsten durchlauf starten alle Intervalle garantiert vor q
                beforeStart = true;
            }
            if (b % 2 == 0) {
                // Endpartition ist linkes Kind → im nächsten Durchlauf enden alle Intervalle garantiert hinter q
                afterEnd = true;
            }
        }
        return new MergedIterator<>(levelIterators);
    }
    //</editor-fold>

    protected int prefix(int level, long t) {
        return (int) (t >> (m - level));
    }

    public boolean isLevelEmpty(int level) {
        return levels[level].isEmpty();
    }

    public boolean isDomainOverlapping(LongRange range) {
        return lowerBound <= range.end && range.st <= upperBound;
    }

    public boolean doesDomainInclude(long value) {
        return lowerBound <= value && value <= upperBound;
    }

    /**
     * Prints the current groupSizes so these can be used for a faster creation of HINT in future builds.
     */
    @SuppressWarnings("unused")
    public void printGroupSizes() {
        String string = Arrays.stream(levels)
                .map(l -> Arrays.stream(l.partitions))
                .map(l -> l.map(p -> String.format(
                        "%d,%d,%d,%d",
                        p.originalsIn.size(),
                        p.originalsAft.size(),
                        p.replicasIn.size(),
                        p.replicasAft.size()
                )))
                .map(l -> l.collect(Collectors.joining(";")))
                .collect(Collectors.joining("|"));
        System.out.println(string);
    }
}

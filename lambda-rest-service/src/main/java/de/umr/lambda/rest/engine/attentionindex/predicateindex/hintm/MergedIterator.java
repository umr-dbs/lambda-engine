package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

import java.util.Iterator;

@SuppressWarnings("CommentedOutCode")
public class MergedIterator<K extends Comparable<K>> implements Iterator<K> {

    ///////////////////////////////////////////////////////////////////////////////
    // to use the Statistics, uncomment all lines annotated with "// STATISTICS" //
    ///////////////////////////////////////////////////////////////////////////////

//    // STATISTICS
//    /**
//     * The number, how many times a {@link CombinedIterator} was created.
//     */
//    public static long statNumberOfMerges = 0;
//
//    // STATISTICS
//    /**
//     * The number of Iterators given via the Constructor.
//     */
//    public static long statNumberOfIteratorsMerged = 0;
//
//    // STATISTICS
//    public static void resetStatistics() {
//        statNumberOfMerges = 0;
//        statNumberOfIteratorsMerged = 0;
//    }

    private final Iterator<K>[] iterators;
    private final int numberOfIterators;
    private final Comparable<K>[] nextValues;
    int remainingIterators;

    @SafeVarargs
    public MergedIterator(Iterator<K>... iterators) {
        // STATISTICS
//        {
//            statNumberOfMerges++;
//            statNumberOfIteratorsMerged += iterators.length;
//        }

        this.iterators = iterators;
        numberOfIterators = iterators.length;
        remainingIterators = numberOfIterators;
        //noinspection unchecked
        this.nextValues = new Comparable[numberOfIterators];

        for (int i = 0; i < iterators.length; i++) {
            Iterator<K> iterator = iterators[i];
            if (iterator.hasNext()) {
                nextValues[i] = iterator.next();
            } else {
                nextValues[i] = null;
                remainingIterators--;
            }

        }

    }

    @Override
    public boolean hasNext() {
        return remainingIterators > 0;
    }

    @SuppressWarnings("unchecked")
    @Override
    public K next() {
        // get smallest interval from all levels
        int minIndex = 0;
        K minValue = (K) nextValues[0];

        for (int i = 1; i < numberOfIterators; i++) {
            var k = nextValues[i];
            if (k != null
                    && (minValue == null || k.compareTo(minValue) < 0)) {
                minValue = (K) k;
                minIndex = i;
            }
        }

        if (iterators[minIndex].hasNext()) {
            nextValues[minIndex] = iterators[minIndex].next();
        } else {
            nextValues[minIndex] = null;
            remainingIterators--;
        }
        return minValue;
    }
}

package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

import java.util.Iterator;

@SuppressWarnings("CommentedOutCode")
public class CombinedIterator<K> implements Iterator<K> {

    ///////////////////////////////////////////////////////////////////////////////
    // to use the Statistics, uncomment all lines annotated with "// STATISTICS" //
    ///////////////////////////////////////////////////////////////////////////////

//    // STATISTICS
//    /**
//     * The number, how many times a {@link CombinedIterator} was created.
//     */
//    public static long statNumberOfCombinations = 0;
//
//    // STATISTICS
//    /**
//     * The number of Iterators given via the Constructor.
//     */
//    public static long statNumberOfIteratorsCombined = 0;
//
//    // STATISTICS
//    public static void resetStatistics() {
//        statNumberOfCombinations = 0;
//        statNumberOfIteratorsCombined = 0;
//    }

    private final Iterator<K>[] iterators;
    Iterator<K> current;
    int i;


    @SafeVarargs
    public CombinedIterator(Iterator<K>... iterators) {
        // STATISTICS
//        {
//            statNumberOfCombinations++;
//            statNumberOfIteratorsCombined += iterators.length;
//        }
        this.iterators = iterators;
        if (iterators.length > 0)
            current = iterators[0];
        else
            current = new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return false;
                }

                @Override
                public K next() {
                    return null;
                }
            };

    }

    private boolean nextIterator() {
        do {
            if (++i < iterators.length) {
                current = iterators[i];
            } else {
                return false;
            }
        } while (!current.hasNext());
        return true;
    }

    @Override
    public boolean hasNext() {
        return current.hasNext() || nextIterator();
    }

    @Override
    public K next() {
        return current.next();
    }
}

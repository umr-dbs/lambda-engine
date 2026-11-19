package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

public class HINTmConfig {
    /**
     * Hint contains of m+1 level (0 to m)
     */
    public final int m;

    /**
     * The Size of each group inside the temporary HINT.
     * Inserts into the full HINT will happen in batches with this size.
     */
    public final int batchSize;

    public final long originalDomainSize;

    /**
     * lowerBound of the original domain
     */
    public final long lowerBound;

    /**
     * upperBound of the original domain
     */
    public final long upperBound;
    private final boolean isPowerOfTwo;

    /**
     * The constant factor of the mapping function.
     */
    private final double mappingFunctionConstPart;


    public HINTmConfig(int m, long lowerBound, long upperBound, int batchSize) {
        this.m = m;
        this.lowerBound = lowerBound;
        this.upperBound = upperBound;
        this.batchSize = batchSize;

        originalDomainSize = upperBound - lowerBound + 1L;
//        System.out.printf("[%d; %d] = [%s; %s]%n", lowerBound, upperBound, Long.toBinaryString(lowerBound), Long.toBinaryString(upperBound));
//        System.out.printf("domain size: %d = %s%n", originalDomainSize, Long.toBinaryString(originalDomainSize));
        isPowerOfTwo = isPowerOfTwo(originalDomainSize);
//        System.out.println(isPowerOfTwo);
        mappingFunctionConstPart = ((double) ((1L << m) - 1L)) / (upperBound - lowerBound);
    }

    private static boolean isPowerOfTwo(long n) {
        return Long.toBinaryString(n).matches("10+");
    }

    public MappingFunction getMappingFunction() {
        if (isPowerOfTwo) {
//            System.out.println("original Domain is power of 2 -> faster mapping function used");
            int originalM = Long.toBinaryString(originalDomainSize).length() - 1;
            if (originalM < m) {
                throw new IllegalArgumentException("The given m is unnecessary large!");
            }
//            System.out.println("originalM = " + originalM + "; m = " + m + ": t >> " + (originalM - m));
            if (lowerBound == 0) {
                return (value) -> mapFast(value, originalM);
            } else {
//                System.out.println("Original domain does not start at 0 -> subtracting each timestamp with " + lowerBound);
                return (value) -> mapFast(value - lowerBound, originalM);
            }
        }
        return this::map;
    }

    /**
     * Maps a given timestamp to fit in the boundaries of this HINT m instance.
     *
     * @param t timestamp with lowerBound <= t <= upperBound
     * @return mapped timestamp
     */
    private long map(long t) {
        return (long) ((t - lowerBound) * mappingFunctionConstPart);
    }

    /**
     * Maps a given timestamp to fit in the boundaries of this HINT m instance.
     * The domain has to be [0, 2^orgM - 1]!
     *
     * @param t timestamp with lowerBound <= t <= upperBound
     * @return mapped timestamp
     */
    private long mapFast(long t, int orgM) {
        return t >> (orgM - m);
    }
}
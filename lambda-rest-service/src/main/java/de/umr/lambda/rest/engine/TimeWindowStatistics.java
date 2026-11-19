package de.umr.lambda.rest.engine;

/**
 * Out-of-order statistics of a query's {@link de.umr.jepc.v2.bridges.nat.epa.impl.window.NativeTimeWindow}.
 */
public class TimeWindowStatistics {

    private final long oooCounter;
    private final long oooWindowCounter;
    private final long totalCounter;

    public TimeWindowStatistics(long oooCounter, long oooWindowCounter, long totalCounter) {
        this.oooCounter = oooCounter;
        this.oooWindowCounter = oooWindowCounter;
        this.totalCounter = totalCounter;
    }

    /** Number of events whose start time arrived out of temporal order relative to what was seen before. */
    public long getOooCounter() {
        return oooCounter;
    }

    /** Number of events dropped because they no longer fit into the currently active window. */
    public long getOooWindowCounter() {
        return oooWindowCounter;
    }

    /** Total number of events the window has processed. */
    public long getTotalCounter() {
        return totalCounter;
    }
}

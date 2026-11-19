package de.umr.lambda.rest.engine.attentionindex;

public class ATreeConfig {
    private final boolean propagationOnDemand;
    private final boolean zeroSuppressionFilter;
    private final boolean logging;
    private final boolean selfAdjust;
    private final boolean reorganize;
    public static final ATreeConfig ALL_BUT_POD_FEATURES = new ATreeConfig(true, true, true, true, false);
    public static final ATreeConfig ALL_FEATURES = new ATreeConfig(true, true, true, true, true);
    public static final ATreeConfig NO_FEATURES = new ATreeConfig(false, false, false, false, false);

    public ATreeConfig(boolean zeroSuppressionFilter, boolean logging, boolean selfAdjust, boolean reorganize, boolean propagationOnDemand) {
        this.zeroSuppressionFilter = zeroSuppressionFilter;
        this.logging = logging;
        this.selfAdjust = selfAdjust;
        this.reorganize = reorganize;
        this.propagationOnDemand = propagationOnDemand;
    }

    public boolean isZeroSuppressionFilter() {
        return zeroSuppressionFilter;
    }

    public boolean isLogging() {
        return logging;
    }

    public boolean isSelfAdjust() {
        return selfAdjust;
    }

    public boolean isReorganize() {
        return reorganize;
    }

    public boolean isPropagationOnDemand() {
        return propagationOnDemand;
    }
}

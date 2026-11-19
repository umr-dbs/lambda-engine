package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;

//import de.umr.chronicledb.index.Interval;
//import de.umr.chronicledb.index.LongRange;
//import de.umr.chronicledb.index.hintm.base.AbstractHINTm;
//import de.umr.chronicledb.index.hintm.model.Level;
//import de.umr.chronicledb.index.hintm.model.TemporaryLevel;

import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.base.AbstractHINTm;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model.Level;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.model.TemporaryLevel;

import java.util.Iterator;
import java.util.function.Predicate;

public class TemporaryHINTm<Value, IntervalImpl extends Interval<Value, IntervalImpl>>
        extends AbstractHINTm<Value, IntervalImpl> {

    protected TemporaryHINTm(HINTmConfig config) {
        super(config);
    }

    @Override
    protected Level<Value, IntervalImpl>[] initializeLevels() {
        final Level<Value, IntervalImpl>[] levels;
        //noinspection unchecked
        levels = new TemporaryLevel[m + 1];
        for (int l = 0; l <= m; l++) {
            levels[l] = new TemporaryLevel<>(l);
        }
        return levels;
    }

    @Override
    protected Level<Value, IntervalImpl>[] initializeLevelsWithGroupSize(int groupSize) {
        final Level<Value, IntervalImpl>[] levels;
        //noinspection unchecked
        levels = new TemporaryLevel[m + 1];
        for (int l = 0; l <= m; l++) {
            levels[l] = new TemporaryLevel<>(l, groupSize);
        }
        return levels;
    }

    @Deprecated
    @Override
    public void insert(Interval<Value, IntervalImpl> interval, boolean isOriginalHINT) {
        throw new UnsupportedOperationException("Ordered Insert is not supported anymore!");
    }

    @Override
    public void updateEntry(IntervalImpl newEntry, Predicate<IntervalImpl> pred, boolean isOriginalHINT) {
        throw new UnsupportedOperationException("Handled by HINTm not by TemporaryHINTm!");
    }

    @Override
    public Iterator<IntervalImpl> overlapFlat(LongRange originalQuery) {
        throw new UnsupportedOperationException("overlapFlat is not supported with a temporary HINTm!");
    }

}

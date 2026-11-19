package de.umr.lambda.rest.engine.attentionindex.predicateindex;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.HINTm;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.HINTmConfig;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.LongRange;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.SimpleInterval;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

public class HINTmPredicateIndex extends PredicateIndex<LongRange> {
    private final HINTm<Integer, SimpleInterval> tree;
    private final int idx;

    public HINTmPredicateIndex(EventSchema schema, String variable, HINTmConfig config) {
        super(schema, variable);
        idx = schema.getAttributeIndex(variables[0]);
        tree = new HINTm<>(config);
    }

    @Override
    public Iterator<Integer> match(Event event) {
        long value = (Long) event.get(idx);
        var range = new LongRange(value, value);
        var iter = tree.overlap(range, true);
        return new Iterator<>() {
            @Override
            public boolean hasNext() {
                return iter.hasNext();
            }

            @Override
            public Integer next() {
                return iter.next().getValue();
            }
        };
    }

    @Override
    public void insert(Expression predicate, LongRange longRange) {
        var interval = new SimpleInterval(longRange, predicate.getId());
        tree.insert(interval, true);
    }

    @Override
    public void delete(int id) {
        throw new RuntimeException("Can't remove from HINTm");
    }

    @Override
    public Set<Integer> getAll() {
        var iter = tree.overlap(new LongRange(0, Long.MAX_VALUE), true);
        var result = new HashSet<Integer>();
        while (iter.hasNext()) {
            var si = iter.next();
            result.add(si.getValue());
        }
        return result;
    }
}

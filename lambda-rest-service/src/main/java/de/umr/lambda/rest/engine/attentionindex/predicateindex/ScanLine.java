package de.umr.lambda.rest.engine.attentionindex.predicateindex;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.bindings.Bindings;
import de.umr.expressions.translation.EvaluableExpression;
import de.umr.expressions.translation.ExpressionTranslator;
import de.umr.expressions.translation.TranslatorException;
import de.umr.jepc.v2.api.util.Pair;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

public class ScanLine extends PredicateIndex<Void> {
    private final Logger log = LogManager.getLogger();
    private final Map<Integer, Pair<Expression, EvaluableExpression<? extends Boolean>>> predicates = new HashMap<>();
    private final EventSchema schema;

    public ScanLine(EventSchema schema) {
        super(schema);
        this.schema = schema;
    }

    @Override
    public Iterator<Integer> match(Event event) {
        var iter = predicates.entrySet().iterator();
        var result = new Iterator<Integer>() {
            private Integer nextOne;

            @Override
            public boolean hasNext() {
                return nextOne != null;
            }

            @Override
            public Integer next() {
                return findNextOne();
            }

            private Integer findNextOne() {
                Integer candidate = null;
                while (candidate == null && iter.hasNext()) {
                    var entry = iter.next();
                    var res = entry.getValue()._2.eval(event);
                    if (res) {
                        candidate = entry.getKey();
                    }
                }
                var result = nextOne;
                nextOne = candidate;
                return result;
            }
        };
        result.findNextOne();
        return result;
    }

    @Override
    public void insert(Expression predicate, Void phantom) {
        try {
            var evaluable = ExpressionTranslator.INSTANCE.translate(predicate, Boolean.class, schema, new Bindings());
            this.predicates.put(predicate.getId(), new Pair<>(predicate, evaluable));
        } catch (TranslatorException e) {
            log.error("Failed to insert expression {} into scanline index", predicate.toString(), e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public void delete(int id) {
        this.predicates.remove(id);
    }

    @Override
    public Set<Integer> getAll() {
        return this.predicates.keySet();
    }
}

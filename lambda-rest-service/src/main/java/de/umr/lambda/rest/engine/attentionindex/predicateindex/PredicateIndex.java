package de.umr.lambda.rest.engine.attentionindex.predicateindex;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;

import java.util.Iterator;
import java.util.Set;

public abstract class PredicateIndex<IndexInfo> {
    protected final String[] variables;
    protected final EventSchema schema;

    public PredicateIndex(EventSchema schema, String... variables) {
        this.variables = variables;
        this.schema = schema;
    }

    public String[] getVariables() {
        return variables;
    }

    public abstract Iterator<Integer> match(Event event);

    public abstract void insert(Expression predicate, IndexInfo indexInfo);

    public abstract void delete(int id);

    public abstract Set<Integer> getAll();
}

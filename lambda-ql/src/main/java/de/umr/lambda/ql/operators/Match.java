package de.umr.lambda.ql.operators;

import de.umr.event.schema.EventSchema;

/**
 * Represents an inline MATCH(...) source — a virtual stream defined by its attribute schema.
 * Extends {@link From} so the existing pipeline logic treats it transparently,
 * while still being identifiable as a raw-stream source for filter extraction
 * (e.g. attention-index building in TransactionEngine).
 */
public class Match extends From {

    /**
     * Creates a new Match operator.
     *
     * @param schema the schema declared in the MATCH(...) clause
     * @param name   the AS tag of the enclosing sfwQuery (used as stream name)
     * @param alias  optional alias (empty string if not given)
     */
    public Match(EventSchema schema, String name, String alias) {
        super(schema, name, alias);
    }

    @Override
    public String toString() {
        return "MATCH(" + name + ")";
    }

    public void setName(String name){
        this.name = name;
    }
}

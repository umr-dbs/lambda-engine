package de.umr.lambda.ql.util;

import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;

public class SingletonSchemaProvider implements SchemaProvider {

    private String name;
    private EventSchema schema;

    public SingletonSchemaProvider(String name, EventSchema eventSchema) {
        this.name = name;
        this.schema = eventSchema.copy();
    }

    @Override
    public EventSchema getSchema(String name) {
        if(name.equalsIgnoreCase(this.name))
            return schema;
        throw new IllegalArgumentException("Stream \"" + name + "\" does not exist.");
    }
}

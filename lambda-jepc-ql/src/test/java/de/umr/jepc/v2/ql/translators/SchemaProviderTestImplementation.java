package de.umr.jepc.v2.ql.translators;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;

/**
 * @author amorgen
 * 27.02.2019 14:37
 */
public class SchemaProviderTestImplementation implements SchemaProvider {
	
	public static SchemaProvider singleton( String name, EventSchema schema ) {
		SchemaProviderTestImplementation result = new SchemaProviderTestImplementation();
		result.registerStream(name, schema);
		return result;
	}

    private Map<String,EventSchema> registeredStreams = new HashMap<>();

    public void registerStream(String stream, EventSchema schema){
        registeredStreams.put(stream.toLowerCase(), schema);
    }

    public void unregisterStream(String stream){
        registeredStreams.remove(stream.toLowerCase());
    }

    public boolean isRegistered(String stream){
        return registeredStreams.containsKey(stream.toLowerCase());
    }

    @Override
    public EventSchema getSchema(String stream) {
        return Optional.ofNullable(registeredStreams.get(stream.toLowerCase()))
        		.orElseThrow( () -> new IllegalArgumentException("Stream \"" + stream + "\" does not exist."));
    }
}

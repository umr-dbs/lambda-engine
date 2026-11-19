package de.umr.lambda.rest.serialization;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jackson.JsonComponent;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.lambda.rest.controller.common.request.ChronicleDBInsertRequest;
import de.umr.lambda.rest.engine.ChronicleEngine;
import de.umr.lambda.rest.serialization.event.EventSerializer;


/**
 * 
 */
@JsonComponent
public class ChronicleDBInsertRequestSerializer extends JsonSerializer<ChronicleDBInsertRequest> {

	private final ChronicleEngine engine;
	
	/**
	 * Creates a new ChronicleDBInsertRequestDeserializer instance
	 * @param engine
	 */
	@Autowired
	public ChronicleDBInsertRequestSerializer(ChronicleEngine engine) {
		this.engine = engine;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public void serialize(ChronicleDBInsertRequest value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
		final EventSchema schema = engine.getSchema(value.getName());
		final EventSerializer es = new EventSerializer(schema);
		
		gen.writeStartObject();
		gen.writeStringField("name", value.getName());
		gen.writeArrayFieldStart("events");
		for ( Event e : value.getEvents() ) {
			es.serialize(e, gen, serializers);
		}
		gen.writeEndArray();
		gen.writeEndObject();
	}
}

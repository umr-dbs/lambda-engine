package de.umr.lambda.rest.deserialization;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import de.umr.lambda.rest.StreamNameNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jackson.JsonComponent;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.lambda.rest.controller.common.request.ChronicleDBInsertRequest;
import de.umr.lambda.rest.deserialization.event.EventDeserializer;
import de.umr.lambda.rest.engine.ChronicleEngine;


/**
 * 
 */
@JsonComponent
public class ChronicleDBInsertRequestDeserializer extends JsonDeserializer<ChronicleDBInsertRequest> {

	private final ChronicleEngine engine;
	
	/**
	 * Creates a new ChronicleDBInsertRequestDeserializer instance
	 * @param engine
	 */
	@Autowired
	public ChronicleDBInsertRequestDeserializer(ChronicleEngine engine) {
		this.engine = engine;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public ChronicleDBInsertRequest deserialize(JsonParser p, DeserializationContext ctxt)
			throws IOException, JsonProcessingException {
		JsonNode node = p.getCodec().readTree(p);

		final JsonNode streamNameNode = node.get("name");
		if(streamNameNode == null){
			throw new IllegalArgumentException("Malformed Insert Request: No name found");
		}
		if(!engine.streamExists(streamNameNode.asText())){
			throw new StreamNameNotFoundException("The stream \"" + streamNameNode.asText() + "\" does not exist.");
		}

		final EventSchema schema = engine.getSchema(streamNameNode.asText());
		final EventDeserializer ed = new EventDeserializer(schema);

		JsonNode eventsNode = node.get("events");
		if(eventsNode == null){
			throw new IllegalArgumentException("Malformed Insert Request: No events found");
		}

		List<Event> events = new ArrayList<>(eventsNode.size());
		for ( JsonNode eventNode : eventsNode ) {
			events.add( ed.deserialize(eventNode.traverse(p.getCodec()), ctxt));
		}
		return new ChronicleDBInsertRequest(streamNameNode.asText(), events);
	}

}

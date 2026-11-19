package de.umr.lambda.rest.deserialization;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import de.umr.lambda.rest.controller.common.request.JEPCCreateQueryRequest;
import org.springframework.boot.jackson.JsonComponent;

import java.io.IOException;

/**
 * 
 */
@JsonComponent
public class JEPCCreateQueryRequestDeserializer extends JsonDeserializer<JEPCCreateQueryRequest> {

	/**
	 * @{inheritDoc}
	 */
	@Override
	public JEPCCreateQueryRequest deserialize(JsonParser p, DeserializationContext deserializationContext) throws IOException, JsonProcessingException {
		JsonNode node = p.getCodec().readTree(p);
		String queryName = node.get("name").asText();
		String queryString = node.get("query").asText();
		return new JEPCCreateQueryRequest(queryName, queryString);
	}
}

package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import de.umr.event.schema.EventSchema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;

@Data
@Builder(builderClassName = "Builder")
@NoArgsConstructor
@AllArgsConstructor
@JsonDeserialize(builder = CreateStreamRequest.Builder.class )
public class CreateStreamRequest {
	
	@NonNull
	@JsonProperty(required = true)
    private String name;
	
	@NonNull
	@JsonProperty(required = true)
	private EventSchema schema;
	
	@JsonPOJOBuilder
    public static class Builder {
    }
	
}
package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;

@Data
@Builder(builderClassName = "Builder")
@NoArgsConstructor
@AllArgsConstructor
@JsonDeserialize(builder = SchemaRequest.Builder.class )
public class SchemaRequest {
	
	@NonNull
	@JsonProperty(required = true)
    private String query;
	
	@JsonPOJOBuilder
    public static class Builder {
    }
}

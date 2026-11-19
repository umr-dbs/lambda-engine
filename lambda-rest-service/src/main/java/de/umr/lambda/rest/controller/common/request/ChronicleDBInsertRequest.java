package de.umr.lambda.rest.controller.common.request;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import de.umr.event.Event;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Builder.Default;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;


@Data
@Builder(builderClassName = "Builder")
@NoArgsConstructor
@AllArgsConstructor
public class ChronicleDBInsertRequest {

	@NonNull
	@JsonProperty(required = true)
    private String name;

	@NonNull
	@Default
	@JsonProperty
    private List<Event> events = List.of();
	
	@JsonPOJOBuilder
    public static class Builder {
    }
}

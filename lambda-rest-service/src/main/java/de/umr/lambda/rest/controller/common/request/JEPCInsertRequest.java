package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;
import de.umr.event.Event;
import lombok.*;
import lombok.Builder.Default;

import java.util.List;


@Data
@Builder(builderClassName = "Builder")
@AllArgsConstructor
public class JEPCInsertRequest {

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

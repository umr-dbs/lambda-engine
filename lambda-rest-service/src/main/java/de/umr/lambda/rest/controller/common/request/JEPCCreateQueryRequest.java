package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;
import lombok.*;

@Data
@Builder(builderClassName = "Builder")
@AllArgsConstructor
public class JEPCCreateQueryRequest {

    @NonNull
    @JsonProperty(required = true)
    private String name;

    @NonNull
    @JsonProperty(required = true)
    private String query;

    @JsonPOJOBuilder
    public static class Builder {
    }
}

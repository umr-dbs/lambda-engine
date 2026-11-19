package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;

import lombok.*;
import lombok.extern.jackson.Jacksonized;

@Data
@Jacksonized @Builder
@NoArgsConstructor
@AllArgsConstructor
public class QueryRegistrationRequest {

    @NonNull
    @JsonProperty(required = true)
    private String queryId;

    @NonNull
    @JsonProperty(required = true)
    private String query;
}
package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;
import lombok.Builder.Default;
import lombok.extern.jackson.Jacksonized;

@Data
@Jacksonized @Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisteredQueryRequest {
    @Default
    @JsonProperty
    private long startTime = Long.MIN_VALUE;

    @Default
    @JsonProperty
    private long endTime = Long.MAX_VALUE;
}
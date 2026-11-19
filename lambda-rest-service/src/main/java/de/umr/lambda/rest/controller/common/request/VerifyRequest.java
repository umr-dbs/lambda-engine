package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class VerifyRequest {

    @NonNull
    @JsonProperty(required = true)
    private String tag;

    @JsonProperty(required = true)
    private long systemTime;
}

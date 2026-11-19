package de.umr.lambda.rest.controller.common.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.NonNull;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RegisterConsumerRequest {

    @NonNull
    @JsonProperty(required = true)
    private String tag;

    @NonNull
    @JsonProperty(required = true)
    private String query;

    @NonNull
    @JsonProperty(required = true)
    private String url;
}

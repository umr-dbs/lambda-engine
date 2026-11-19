package de.umr.lambda.rest.engine.util;


import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NonNull;

@Data
@AllArgsConstructor
@Builder(builderClassName = "Builder")
public class JEPCSubscribeInfo {

    private String queryName;

    private String url;

    private boolean batchSink;

    private int granularity;

    @JsonPOJOBuilder
    public static class Builder {
    }
}

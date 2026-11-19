package de.umr.lambda.rest.engine.util;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;

public class JEPCSubscribeInfoSerializer extends JsonSerializer<JEPCSubscribeInfo> {
    @Override
    public void serialize(JEPCSubscribeInfo jepcSubscribeInfo, JsonGenerator jsonGenerator, SerializerProvider serializerProvider) throws IOException {
        jsonGenerator.writeStartObject();
        jsonGenerator.writeStringField("queryName", jepcSubscribeInfo.getQueryName());
        jsonGenerator.writeStringField("url", jepcSubscribeInfo.getUrl());
        jsonGenerator.writeBooleanField("batchSink", jepcSubscribeInfo.isBatchSink());
        jsonGenerator.writeNumberField("granularity", jepcSubscribeInfo.getGranularity());
        jsonGenerator.writeEndObject();
    }
}

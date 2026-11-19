package de.umr.lambda.rest.serialization;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import de.umr.lambda.rest.controller.common.response.JEPCQueryResponse;
import de.umr.lambda.rest.serialization.event.EventSerializer;
import org.springframework.boot.jackson.JsonComponent;

import java.io.IOException;

@JsonComponent
public class JEPCQueryResponseSerializer extends JsonSerializer<JEPCQueryResponse> {

    @Override
    public void serialize(JEPCQueryResponse value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        final EventSerializer es = new EventSerializer(value.getEventSchema());
        gen.writeStartObject();
        gen.writeStringField("name", value.getQueryName());
        gen.writeArrayFieldStart("events");
        es.serialize(value.getEvent(), gen, serializers);
        gen.writeEndArray();
        gen.writeEndObject();
    }
}

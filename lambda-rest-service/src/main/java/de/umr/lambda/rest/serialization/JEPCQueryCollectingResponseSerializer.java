package de.umr.lambda.rest.serialization;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import de.umr.event.Event;
import de.umr.lambda.rest.controller.common.response.JEPCQueryCollectingResponse;
import de.umr.lambda.rest.serialization.event.EventSerializer;
import org.springframework.boot.jackson.JsonComponent;

import java.io.IOException;

@JsonComponent
public class JEPCQueryCollectingResponseSerializer extends JsonSerializer<JEPCQueryCollectingResponse> {

    @Override
    public void serialize(JEPCQueryCollectingResponse value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        final EventSerializer es = new EventSerializer(value.getEventSchema());
        gen.writeStartObject();
        gen.writeStringField("queryName", value.getQueryName());
        gen.writeArrayFieldStart("events");
        for(Event e : value.getEvents())
            es.serialize(e, gen, serializers);
        gen.writeEndArray();
        gen.writeEndObject();
    }
}

package de.umr.lambda.rest.serialization;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import de.umr.event.Event;
import de.umr.lambda.rest.controller.common.response.WhatIfResponse;
import org.springframework.boot.jackson.JsonComponent;

import java.io.IOException;

@JsonComponent
public class WhatIfResponseSerializer extends JsonSerializer<WhatIfResponse> {

    @Override
    public void serialize(WhatIfResponse value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        gen.writeStartArray();
        for (Event event : value.getEvents()) {
            gen.writeStartObject();
            gen.writeArrayFieldStart("attributes");
            for (int i = 0; i < event.getNumberOfAttributes(); i++)
                gen.writeObject(event.get(i));
            gen.writeEndArray();
            gen.writeNumberField("tstart", event.getT1());
            gen.writeNumberField("tend", event.getT2());
            gen.writeNumberField("systemTimeStart", event.getStartingSystemTime());
            gen.writeNumberField("systemTimeEnd", event.getEndingSystemTime());
            gen.writeEndObject();
        }
        gen.writeEndArray();
    }
}

package de.umr.lambda.rest.serialization;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import de.umr.event.Event;
import de.umr.lambda.rest.controller.common.response.VerifyResponse;
import de.umr.lambda.rest.serialization.event.EventSerializer;
import org.springframework.boot.jackson.JsonComponent;

import java.io.IOException;
import java.util.Comparator;
import java.util.Iterator;
import java.util.PriorityQueue;

@JsonComponent
public class VerifyResponseSerializer extends JsonSerializer<VerifyResponse> {

    private static final class Head {
        final Event event;
        final Iterator<Event> rest;
        final EventSerializer eventSerializer;

        Head(Event event, Iterator<Event> rest, EventSerializer eventSerializer) {
            this.event = event;
            this.rest = rest;
            this.eventSerializer = eventSerializer;
        }
    }

    /** The streams are merged into one array, in the order the events reached the engine. */
    @Override
    public void serialize(VerifyResponse value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        PriorityQueue<Head> pq = new PriorityQueue<>(
                Comparator.comparingLong(h -> h.event.getStartingSystemTime())
        );

        for (VerifyResponse.StreamEntry entry : value.getEntries()) {
            EventSerializer es = new EventSerializer(entry.getSchema());
            Iterator<Event> events = entry.getEvents().iterator();
            if (events.hasNext())
                pq.add(new Head(events.next(), events, es));
        }

        gen.writeStartArray();

        while (!pq.isEmpty()) {
            Head head = pq.poll();
            head.eventSerializer.serialize(head.event, gen, serializers);

            if (head.rest.hasNext())
                pq.add(new Head(head.rest.next(), head.rest, head.eventSerializer));
        }

        gen.writeEndArray();
    }
}

package de.umr.lambda.rest.controller.common.response;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;

import java.util.List;

@Data
@AllArgsConstructor
public class JEPCQueryCollectingResponse {
    @NonNull
    private final String queryName;

    @NonNull
    private final List<Event> events;

    @NonNull
    private final EventSchema eventSchema;
}

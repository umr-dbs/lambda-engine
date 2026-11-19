package de.umr.lambda.rest.controller.common.response;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NonNull;

@Data
@AllArgsConstructor
public class JEPCQueryResponse {
    @NonNull
    private final String queryName;

	@NonNull
    private final Event event;

    @NonNull
    private final EventSchema eventSchema;
}

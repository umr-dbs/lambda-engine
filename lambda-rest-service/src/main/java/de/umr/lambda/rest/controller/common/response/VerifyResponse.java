package de.umr.lambda.rest.controller.common.response;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.List;

@Getter
@RequiredArgsConstructor
public class VerifyResponse {

    private final List<StreamEntry> entries;

    @Getter
    @RequiredArgsConstructor
    public static class StreamEntry {
        private final String streamName;
        private final List<Event> events;
        private final EventSchema schema;
    }
}

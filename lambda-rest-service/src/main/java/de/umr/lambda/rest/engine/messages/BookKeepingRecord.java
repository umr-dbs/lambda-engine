package de.umr.lambda.rest.engine.messages;

import de.umr.event.Event;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public class BookKeepingRecord {
    private final String streamName;
    private final Event event;
}

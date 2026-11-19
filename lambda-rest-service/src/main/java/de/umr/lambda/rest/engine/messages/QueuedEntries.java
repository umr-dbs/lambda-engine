package de.umr.lambda.rest.engine.messages;

import de.umr.event.Event;
import lombok.Getter;
import lombok.Setter;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Events of one stream waiting to be written. This is the message of the incoming queue. */
@Getter
public final class QueuedEntries {

    private final String streamName;
    private final List<Event> events;

    private final boolean notifyJepc;

    private final CompletableFuture<Long> applied = new CompletableFuture<>();
    @Setter
    private long assignedSystemTime = -1L;

    public QueuedEntries(String streamName, List<Event> events, boolean notifyJepc) {
        this.streamName = streamName;
        this.events = events;
        this.notifyJepc = notifyJepc;
    }

    /** An empty entry used to wait until everything queued before it has been written. */
    public static QueuedEntries barrier() {
        return new QueuedEntries("BARRIER", Collections.emptyList(), false);
    }
}

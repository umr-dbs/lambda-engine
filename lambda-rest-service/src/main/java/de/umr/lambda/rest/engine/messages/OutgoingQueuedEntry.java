package de.umr.lambda.rest.engine.messages;

import de.umr.event.Event;
import de.umr.jepc.v2.api.provider.EventSink;
import lombok.Getter;
import lombok.Setter;

import java.util.concurrent.CompletableFuture;

/** One result event produced by a subscription. This is the message of the outgoing queue. */
@Getter
public final class OutgoingQueuedEntry {

    private final String streamName;
    private final Event event;
    private final EventSink delegate;
    private final CompletableFuture<Long> applied;
    @Setter
    private long assignedSystemTime = -1L;

    public OutgoingQueuedEntry(String streamName, Event event, EventSink delegate) {
        this(streamName, event, delegate, null);
    }

    private OutgoingQueuedEntry(String streamName, Event event, EventSink delegate,
                                CompletableFuture<Long> applied) {
        this.streamName = streamName;
        this.event = event;
        this.delegate = delegate;
        this.applied = applied;
    }

    /** An empty entry used to wait until every result queued before it has been written. */
    public static OutgoingQueuedEntry barrier() {
        return new OutgoingQueuedEntry("BARRIER", null, null, new CompletableFuture<>());
    }
}

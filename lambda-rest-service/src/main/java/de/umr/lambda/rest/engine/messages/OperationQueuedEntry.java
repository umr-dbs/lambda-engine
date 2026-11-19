package de.umr.lambda.rest.engine.messages;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.jepc.v2.api.provider.EventSink;
import de.umr.lambda.rest.engine.Compression;
import de.umr.lambda.rest.engine.QueueBasedTransactionalEngine;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;


@Getter
public class OperationQueuedEntry {

    public static final String OP_REGISTER_STREAM = "registerStream";
    public static final String OP_REGISTER_CLUSTERED_INDEX = "registerClusteredIndex";
    public static final String OP_REMOVE_STREAM = "removeStream";
    public static final String OP_REGISTER_CONSUMER = "registerConsumer";
    public static final String OP_REMOVE_CONSUMER = "unsubscribe";
    public static final String OP_SUBSCRIBE = "subscribe";
    public static final String OP_ADJUST_TAG = "adjustTag";
    public static final String OP_SET_RESULT_DELEGATE = "setResultDelegate";
    public static final String OP_RECORD_ONLY = "record";

    private final String operation;

    private final List<BookKeepingRecord> records = new ArrayList<>();

    private final String target;
    private final EventSchema schema;
    private final Compression compression;
    private final List<String> streamNames;
    private final String query;
    private final String url;
    private final EventSink delegate;

    @Setter
    private String returnedTag;
    @Setter
    private QueueBasedTransactionalEngine.QueueingPersistingEventSink sink;

    private final CompletableFuture<Long> applied = new CompletableFuture<>();
    @Setter
    private long assignedSystemTime = -1L;

    private OperationQueuedEntry(String operation, String streamName, Event event, String target,
                                 EventSchema schema, Compression compression,
                                 List<String> streamNames, String query,
                                 String url, EventSink delegate) {
        this.operation = operation;
        if (event != null)
            this.records.add(new BookKeepingRecord(streamName, event));
        this.target = target;
        this.schema = schema;
        this.compression = compression;
        this.streamNames = streamNames;
        this.query = query;
        this.url = url;
        this.delegate = delegate;
    }

    /** A record with no store side: contribute and adjust entries. */
    public static OperationQueuedEntry record(String operation, String streamName, Event event) {
        return new OperationQueuedEntry(operation, streamName, event, streamName,
                null, null, null, null, null, null);
    }

    public static OperationQueuedEntry registerStream(String streamName, Event event, String target,
                                                      EventSchema schema, Compression compression) {
        return new OperationQueuedEntry(OP_REGISTER_STREAM, streamName, event, target,
                schema, compression, null, null, null, null);
    }

    public static OperationQueuedEntry registerClusteredIndex(String streamName, Event event, String indexName,
                                                              List<String> streamNames, EventSchema schema,
                                                              Compression compression) {
        return new OperationQueuedEntry(OP_REGISTER_CLUSTERED_INDEX, streamName, event, indexName,
                schema, compression, streamNames, null, null, null);
    }

    public static OperationQueuedEntry removeStream(String target) {
        return new OperationQueuedEntry(OP_REMOVE_STREAM, null, null, target,
                null, null, null, null, null, null);
    }

    public static OperationQueuedEntry registerConsumer(String streamName, Event event, String tag, String query) {
        return new OperationQueuedEntry(OP_REGISTER_CONSUMER, streamName, event, tag,
                null, null, null, query, null, null);
    }

    public static OperationQueuedEntry removeConsumer(String streamName, Event event, String tag) {
        return new OperationQueuedEntry(OP_REMOVE_CONSUMER, streamName, event, tag,
                null, null, null, null, null, null);
    }

    /** The query is compiled by the writer thread, so the caller hands over the text only. */
    public static OperationQueuedEntry subscribe(String tagU, String query, String url) {
        return new OperationQueuedEntry(OP_SUBSCRIBE, null, null, tagU,
                null, null, null, query, url, null);
    }

    public static OperationQueuedEntry adjustTag(String tagU, String newQuery) {
        return new OperationQueuedEntry(OP_ADJUST_TAG, null, null, tagU,
                null, null, null, newQuery, null, null);
    }

    public static OperationQueuedEntry setResultDelegate(String tagU, EventSink delegate) {
        return new OperationQueuedEntry(OP_SET_RESULT_DELEGATE, null, null, tagU,
                null, null, null, null, null, delegate);
    }
}

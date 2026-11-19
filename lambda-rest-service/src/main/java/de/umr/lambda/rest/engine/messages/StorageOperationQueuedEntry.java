package de.umr.lambda.rest.engine.messages;

import de.umr.chronicledb.common.query.range.Range;
import lombok.Getter;

import java.util.concurrent.CompletableFuture;


@Getter
public class StorageOperationQueuedEntry {

    public static final String OP_VERIFY = "verify";
    public static final String OP_QUERY = "query";
    public static final String OP_WHAT_IF = "whatIf";
    public static final String OP_SCHEMA = "getSchema";
    public static final String OP_EVENT_COUNT = "getEventCount";

    private final String operation;
    private final String target;
    private final String query;
    private final Range<Long> systemTimeInterval;


    private final CompletableFuture<Object> result = new CompletableFuture<>();

    private StorageOperationQueuedEntry(String operation, String target, String query,
                                        Range<Long> systemTimeInterval) {
        this.operation = operation;
        this.target = target;
        this.query = query;
        this.systemTimeInterval = systemTimeInterval;
    }

    public static StorageOperationQueuedEntry verify(String tagU, long systemTime) {
        return new StorageOperationQueuedEntry(OP_VERIFY, tagU, null,
                new Range<>(systemTime, systemTime, true, true));
    }

    public static StorageOperationQueuedEntry query(String query, Range<Long> systemTimeInterval) {
        return new StorageOperationQueuedEntry(OP_QUERY, null, query, systemTimeInterval);
    }

    public static StorageOperationQueuedEntry whatIf(String query, Range<Long> systemTimeInterval) {
        return new StorageOperationQueuedEntry(OP_WHAT_IF, null, query, systemTimeInterval);
    }

    public static StorageOperationQueuedEntry schema(String streamName) {
        return new StorageOperationQueuedEntry(OP_SCHEMA, streamName, null, null);
    }

    public static StorageOperationQueuedEntry eventCount(String streamName) {
        return new StorageOperationQueuedEntry(OP_EVENT_COUNT, streamName, null, null);
    }
}

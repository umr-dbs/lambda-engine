package de.umr.lambda.rest.controller;

import de.umr.chronicledb.common.query.range.Range;
import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.lambda.rest.controller.common.request.AdjustTagRequest;
import de.umr.lambda.rest.controller.common.request.ChronicleDBInsertRequest;
import de.umr.lambda.rest.controller.common.request.CreateStreamRequest;
import de.umr.lambda.rest.controller.common.request.QueryRequest;
import de.umr.lambda.rest.controller.common.request.RegisterClusteredIndexRequest;
import de.umr.lambda.rest.controller.common.request.RegisterConsumerRequest;
import de.umr.lambda.rest.controller.common.request.VerifyRequest;
import de.umr.lambda.rest.controller.common.response.EngineStatusResponse;
import de.umr.lambda.rest.controller.common.response.JEPCQueryCollectingResponse;
import de.umr.lambda.rest.controller.common.response.VerifyResponse;
import de.umr.lambda.rest.controller.common.response.WhatIfResponse;
import de.umr.lambda.rest.engine.Compression;
import de.umr.lambda.rest.engine.QueueBasedTransactionalEngine;
import de.umr.lambda.rest.engine.TimeWindowStatistics;
import de.umr.lambda.rest.engine.TransactionEngine;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;


@RestController
@ConditionalOnProperty("lambda.queue.transaction.controller.enabled")
@RequestMapping("/queue")
public class QueueTransactionController {

    private static final Logger log = LoggerFactory.getLogger(QueueTransactionController.class);

    private final QueueBasedTransactionalEngine engine;

    @Autowired
    public QueueTransactionController(QueueBasedTransactionalEngine engine) {
        this.engine = engine;
    }

    // ------------------------------------------------------------------ streams

    @Operation(summary = "Registers a new stream in both engines")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Stream registered"),
            @ApiResponse(responseCode = "400", description = "Bad request, or the name is already taken"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/streams")
    @ResponseStatus(HttpStatus.CREATED)
    public void registerStream(@RequestBody CreateStreamRequest request,
                               @RequestParam(defaultValue = "LZ4") Compression compression) throws Exception {
        log.debug("Registering stream '{}' with compression={}.", request.getName(), compression);
        engine.registerStream(request.getName().toUpperCase(), request.getSchema(), compression);
    }

    @Operation(summary = "Registers several streams of one schema behind a clustered index")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Clustered index registered"),
            @ApiResponse(responseCode = "400", description = "Bad request"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/streams/clustered")
    @ResponseStatus(HttpStatus.CREATED)
    public void registerClusteredIndex(@RequestBody RegisterClusteredIndexRequest request,
                                       @RequestParam(defaultValue = "LZ4") Compression compression) throws Exception {
        log.debug("Registering clustered index '{}' over {}.", request.getIndexName(), request.getStreamNames());
        engine.registerClusteredIndex(request.getIndexName().toUpperCase(),
                request.getStreamNames(), request.getSchema(), compression);
    }


    @Operation(summary = "Removes a stream from both engines")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Stream removed"),
            @ApiResponse(responseCode = "400", description = "No stream of that name is registered"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @DeleteMapping("/streams/{name}")
    @ResponseStatus(HttpStatus.OK)
    public void removeStream(@PathVariable String name) throws Exception {
        log.debug("Removing stream '{}'.", name);
        engine.removeStream(name.toUpperCase());
    }

    @Operation(summary = "Returns the schema of a stream")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Schema returned"),
            @ApiResponse(responseCode = "400", description = "No stream of that name is registered")
    })
    @GetMapping("/streams/{name}/schema")
    @ResponseStatus(HttpStatus.OK)
    public EventSchema getSchema(@PathVariable String name) {
        return engine.getSchema(name.toUpperCase());
    }

    @Operation(summary = "Returns how many events a stream holds")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Count returned"),
            @ApiResponse(responseCode = "400", description = "No stream of that name is registered")
    })
    @GetMapping("/streams/{name}/count")
    @ResponseStatus(HttpStatus.OK)
    public Map<String, Object> getEventCount(@PathVariable String name) throws Exception {
        return Map.of("stream", name.toUpperCase(), "eventCount", engine.getEventCount(name));
    }


    @Operation(summary = "Adds events to a stream")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Events queued, and written when await=true"),
            @ApiResponse(responseCode = "404", description = "The stream does not exist"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/insert")
    @ResponseStatus(HttpStatus.OK)
    public void insert(@RequestBody ChronicleDBInsertRequest request,
                       @RequestParam(defaultValue = "false") boolean await) throws Exception {
        log.debug("Inserting {} event(s) into '{}'.", request.getEvents().size(), request.getName());
        engine.pushBatch(request.getName().toUpperCase(), request.getEvents());
        if (await)
            engine.awaitApplied();
    }

    @Operation(summary = "Adds events to several streams in one request")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Events queued, and written when await=true"),
            @ApiResponse(responseCode = "404", description = "One of the streams does not exist"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/insert/many")
    @ResponseStatus(HttpStatus.OK)
    public void insertMany(@RequestBody List<ChronicleDBInsertRequest> requests,
                           @RequestParam(defaultValue = "false") boolean await) throws Exception {
        for (ChronicleDBInsertRequest request : requests)
            engine.pushBatch(request.getName().toUpperCase(), request.getEvents());
        if (await)
            engine.awaitApplied();
    }

    @Operation(summary = "Waits until everything queued so far has been written")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Everything queued before this call is on disk"),
            @ApiResponse(responseCode = "500", description = "The writer is not making progress")
    })
    @PostMapping("/await")
    @ResponseStatus(HttpStatus.OK)
    public void awaitApplied() throws Exception {
        engine.awaitApplied();
    }


    @Operation(summary = "Subscribes a consumer query and sends its results to a URL")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Subscription created"),
            @ApiResponse(responseCode = "400", description = "Bad query, or the tag is already taken"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.CREATED)
    public void subscribe(@RequestBody RegisterConsumerRequest request) throws Exception {
        log.debug("Subscribing '{}' to '{}'.", request.getTag(), request.getUrl());
        engine.subscribe(request.getTag(), request.getQuery(), request.getUrl());
    }

    @Operation(summary = "Replaces the query of an existing subscription")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Query replaced"),
            @ApiResponse(responseCode = "400", description = "Bad query, or no such subscription"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PutMapping("/subscriptions/{tag}")
    @ResponseStatus(HttpStatus.OK)
    public void adjustTag(@PathVariable String tag, @RequestBody AdjustTagRequest request) throws Exception {
        log.debug("Adjusting subscription '{}'.", tag);
        engine.adjustTag(tag, request.getQuery());
    }

    @Operation(summary = "Removes a subscription")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Subscription removed"),
            @ApiResponse(responseCode = "400", description = "No such subscription"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @DeleteMapping("/subscriptions/{tag}")
    @ResponseStatus(HttpStatus.OK)
    public void unsubscribe(@PathVariable String tag) throws Exception {
        log.debug("Unsubscribing '{}'.", tag);
        engine.unsubscribe(tag);
    }

    @Operation(summary = "Returns the out-of-order statistics of a subscription's time window")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Statistics returned"),
            @ApiResponse(responseCode = "404", description = "The subscription has no time window")
    })
    @GetMapping("/subscriptions/{tag}/statistics")
    @ResponseStatus(HttpStatus.OK)
    public TimeWindowStatistics getTimeWindowStatistics(@PathVariable String tag) throws Exception {
        return engine.getTimeWindowStatistics(tag.toUpperCase())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Subscription '" + tag.toUpperCase() + "' has no time window."));
    }


    @Operation(summary = "Returns the events behind one stored result")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Contributing events returned"),
            @ApiResponse(responseCode = "400", description = "No result for that tag and system time"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/verify")
    @ResponseStatus(HttpStatus.OK)
    public VerifyResponse verify(@RequestBody VerifyRequest request) throws Exception {
        log.debug("Verifying tag '{}' at systemTime={}.", request.getTag(), request.getSystemTime());
        return engine.verify(request.getTag(), request.getSystemTime());
    }

    @Operation(summary = "Runs an ad-hoc query over a system time interval")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Query result returned"),
            @ApiResponse(responseCode = "400", description = "Bad query, empty interval, or unknown stream"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/query")
    @ResponseStatus(HttpStatus.OK)
    public JEPCQueryCollectingResponse query(@RequestBody QueryRequest request) throws Exception {
        log.debug("Running ad-hoc query over [{}, {}].", request.getStartTime(), request.getEndTime());
        TransactionEngine.QueryResult result =
                engine.query(request.getQuery(), request.getStartTime(), request.getEndTime());
        return new JEPCQueryCollectingResponse("query", result.getEvents(), result.getSchema());
    }


    @Operation(summary = "Replays stored events through a query that is not subscribed")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Hypothetical results returned"),
            @ApiResponse(responseCode = "400", description = "Bad query or empty interval"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    @PostMapping("/whatif")
    @ResponseStatus(HttpStatus.OK)
    public WhatIfResponse whatIf(@RequestBody QueryRequest request) throws Exception {
        log.debug("Running what-if over [{}, {}].", request.getStartTime(), request.getEndTime());
        List<Event> events = engine.whatIf(request.getQuery(),
                new Range<>(request.getStartTime(), request.getEndTime(), true, true));
        return new WhatIfResponse(events);
    }


    @Operation(summary = "Returns the queue depths and what the writer has applied so far")
    @ApiResponse(responseCode = "200", description = "Status returned")
    @GetMapping("/status")
    @ResponseStatus(HttpStatus.OK)
    public EngineStatusResponse status() {
        return new EngineStatusResponse(
                engine.isRunning(),
                engine.getMetadata().size(),
                engine.getIncoming().size(),
                engine.getOutgoing().size(),
                engine.getQueryQueue().size(),
                engine.getAppliedMetadata().get(),
                engine.getAppliedMetadataBatches().get(),
                engine.getAppliedEvents().get(),
                engine.getAppliedBatches().get(),
                engine.getAppliedResults().get(),
                engine.getAppliedResultBatches().get(),
                engine.getAppliedStorageOperations().get(),
                engine.getSystemTimeSequenceProvider().getLastSystemTimeSequence(),
                engine.getQueryIndexEvaluated(),
                engine.getQueryIndexConsidered());
    }

    @Operation(summary = "Starts the writer thread if it is not running")
    @ApiResponse(responseCode = "200", description = "Writer running")
    @PostMapping("/writer/start")
    @ResponseStatus(HttpStatus.OK)
    public EngineStatusResponse startWriter() {
        engine.startWriter();
        return status();
    }


    @Operation(summary = "Stops the writer thread after flushing the queues")
    @ApiResponse(responseCode = "200", description = "Writer stopped and queues flushed")
    @PostMapping("/writer/stop")
    @ResponseStatus(HttpStatus.OK)
    public EngineStatusResponse stopWriter() {
        engine.stopWriter();
        return status();
    }
}

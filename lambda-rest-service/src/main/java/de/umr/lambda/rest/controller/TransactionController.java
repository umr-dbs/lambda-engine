package de.umr.lambda.rest.controller;

import de.umr.event.Event;
import de.umr.lambda.rest.controller.common.request.ChronicleDBInsertRequest;
import de.umr.lambda.rest.controller.common.request.CreateStreamRequest;
import de.umr.lambda.rest.controller.common.request.RegisterConsumerRequest;
import de.umr.lambda.rest.controller.common.request.VerifyRequest;
import de.umr.lambda.rest.controller.common.response.VerifyResponse;
import de.umr.lambda.rest.engine.TransactionEngine;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
@ConditionalOnProperty("lambda.transaction.controller.enabled")
@RequestMapping("/transaction")
public class TransactionController {

    private static final Logger log = LoggerFactory.getLogger(TransactionController.class);

    private final TransactionEngine transactionEngine;

    @Autowired
    public TransactionController(TransactionEngine transactionEngine) {
        this.transactionEngine = transactionEngine;
    }

    @Operation(summary = "Adds elements to the stream")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Elements successfully added to the stream"),
            @ApiResponse(responseCode = "400", description = "Bad Request, check json format",
                    content = {
                            @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                                    schema = @Schema(ref = "#/components/schemas/DummyChronicleDBInsertRequestSchema"))
                    }),
            @ApiResponse(responseCode = "404", description = "The stream name does not exist. If stream name exists make sure you typed: \"/insert\" correctly", content = @Content),
            @ApiResponse(responseCode = "405", description = "Request method 'GET/DELETE' not supported"),
            @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    @PostMapping("/insert")
    @ResponseStatus(HttpStatus.OK)
    public void insert(@Schema(ref = "#/components/schemas/DummyChronicleDBInsertRequestSchema") @RequestBody ChronicleDBInsertRequest input) {
        log.debug("Received insert request: {}, {}.", input.getName(), input);
        for (Event e : input.getEvents()) {
            transactionEngine.pushEvent(input.getName().toUpperCase(), e);
        }
    }

    @Operation(summary = "Registers a new stream")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Stream successfully registered"),
            @ApiResponse(responseCode = "400", description = "Bad Request"),
            @ApiResponse(responseCode = "409", description = "A stream with this name already exists"),
            @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    @PostMapping("/register/stream")
    @ResponseStatus(HttpStatus.CREATED)
    public void registerStream(@RequestBody CreateStreamRequest request) throws Exception {
        log.debug("Registering stream: {}.", request.getName());
        transactionEngine.registerStream(request.getName().toUpperCase(), request.getSchema());
    }

    @Operation(summary = "Registers a consumer query")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Consumer successfully registered"),
            @ApiResponse(responseCode = "400", description = "Bad Request"),
            @ApiResponse(responseCode = "409", description = "A consumer with this name already exists"),
            @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    @PostMapping("/register/consumer")
    @ResponseStatus(HttpStatus.CREATED)
    public void registerConsumer(@RequestBody RegisterConsumerRequest request) throws Exception {
        log.debug("Registering consumer query: {}.", request.getQuery());
        transactionEngine.subscribe(request.getTag(), request.getQuery(), request.getUrl());
    }

    @Operation(summary = "Verifies events for a given tag and system time")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Verification successful"),
            @ApiResponse(responseCode = "400", description = "Bad Request"),
            @ApiResponse(responseCode = "404", description = "No event found for the given tag and system time"),
            @ApiResponse(responseCode = "500", description = "Internal Server Error")
    })
    @PostMapping("/verify")
    @ResponseStatus(HttpStatus.OK)
    public VerifyResponse verify(@RequestBody VerifyRequest request) throws Exception {
        log.debug("Verifying tag: {}, systemTime: {}.", request.getTag(), request.getSystemTime());
        return transactionEngine.verify(request.getTag(), request.getSystemTime());
    }
}

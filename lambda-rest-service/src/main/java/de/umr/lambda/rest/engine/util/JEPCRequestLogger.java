package de.umr.lambda.rest.engine.util;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import de.umr.event.ex.EPException;
import de.umr.event.schema.EventSchema;
import de.umr.jepc.v2.api.util.Pair;
import de.umr.lambda.rest.deserialization.EventSchemaDeserializer;
import de.umr.lambda.rest.deserialization.primitives.PairDeserializer;
import de.umr.lambda.rest.engine.JEPCEngine;
import de.umr.lambda.rest.serialization.EventSchemaSerializer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class JEPCRequestLogger {
    private final Path      basePath;
    private static final String	STREAMS_FILE_NAME = "streams.json";
    private static final String	QUERIES_FILE_NAME = "queries.json";
    private static final String	SUBSCRIPTIONS_FILE_NAME = "subscriptions.json";

    private final List<Pair<String, EventSchema>> streams = new ArrayList<>();
    private final List<Pair<String, String>> queries = new ArrayList<>();
    private final List<JEPCSubscribeInfo> subscriptions = new ArrayList<>();
    private final ObjectMapper objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public JEPCRequestLogger(Path basePath) {
        this.basePath = basePath;
        var eventSchemaSerializerModule = new SimpleModule("EventSchemaSerializer")
                .addSerializer(EventSchema.class, new EventSchemaSerializer());
        var eventSchemaDeserializerModule = new SimpleModule("EventSchemaDeserializer")
                .addDeserializer(EventSchema.class, new EventSchemaDeserializer());
        var pairDeserializerModule = new SimpleModule("PairDeserializer")
                .addDeserializer(Pair.class, new PairDeserializer());
        var jepcSubscribeInfoSerializer = new SimpleModule("JepcSubscribeInfoSerializer")
                .addSerializer(JEPCSubscribeInfo.class, new JEPCSubscribeInfoSerializer());
        var jepcSubscribeInfoDeserializer = new SimpleModule("JepcSubscribeInfoDeserializer")
                .addDeserializer(JEPCSubscribeInfo.class, new JEPCSubscribeInfoDeserializer());
        objectMapper.registerModule(eventSchemaSerializerModule);
        objectMapper.registerModule(eventSchemaDeserializerModule);
        objectMapper.registerModule(pairDeserializerModule);
        objectMapper.registerModule(jepcSubscribeInfoSerializer);
        objectMapper.registerModule(jepcSubscribeInfoDeserializer);
    }

    public void putStream(String streamName, EventSchema streamSchema) throws IOException {
        streams.add(new Pair<>(streamName, streamSchema));
        objectMapper.writeValue(basePath.resolve(STREAMS_FILE_NAME).toFile(), streams);
    }
    public void deleteStream(String streamName) throws IOException {
        streams.removeIf(x -> x._1.equals(streamName));
        objectMapper.writeValue(basePath.resolve(STREAMS_FILE_NAME).toFile(), streams);
    }
    public void putQuery(String queryName, String queryRequest) throws IOException {
        queries.add(new Pair<>(queryName, queryRequest));
        objectMapper.writeValue(basePath.resolve(QUERIES_FILE_NAME).toFile(), queries);
    }
    public void deleteQuery(String queryName) throws IOException {
        queries.removeIf(x -> x._1.equals(queryName));
        objectMapper.writeValue(basePath.resolve(QUERIES_FILE_NAME).toFile(), queries);
    }
    public void putSubscription(String queryName, String url, boolean isBatchSink, int granularity) throws IOException {
        subscriptions.add(new JEPCSubscribeInfo(queryName, url, isBatchSink, granularity));
        objectMapper.writeValue(basePath.resolve(SUBSCRIPTIONS_FILE_NAME).toFile(),subscriptions);
    }

    public void loadState(JEPCEngine jepcEngine) throws IOException, EPException {
        if(basePath.resolve(STREAMS_FILE_NAME).toFile().exists()) {
            var streamsLoaded = objectMapper.readValue(basePath.resolve(STREAMS_FILE_NAME).toFile(),
                    new TypeReference<List<Pair<String, EventSchema>>>() {});
            for(Pair<String, EventSchema> pair : streamsLoaded){
                jepcEngine.registerStream(pair._1, pair._2);
            }
        }
    }
}

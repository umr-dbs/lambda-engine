package de.umr.lambda.rest.engine;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SystemTimeEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.logical.True;
import de.umr.jepc.v2.api.EPProvider;
import de.umr.jepc.v2.api.bridge.EPBridge;
import de.umr.jepc.v2.api.bridge.EventChannel;
import de.umr.jepc.v2.api.epa.*;
import de.umr.jepc.v2.api.provider.*;
import de.umr.jepc.v2.api.util.Pair;
import de.umr.jepc.v2.bridges.nat.NativeBridgeFactory;
import de.umr.jepc.v2.bridges.nat.epa.NativeOperator;
import de.umr.jepc.v2.bridges.nat.epa.impl.window.NativeTimeWindow;
import de.umr.jepc.v2.bridges.nat.epn.OperatorNode;
import de.umr.jepc.v2.provider.def.DefaultEPProvider;
import de.umr.jepc.v2.provider.def.FilterIndexEPProvider;
import de.umr.jepc.v2.provider.def.handler.EPAHandler;
import de.umr.jepc.v2.provider.def.handler.Query;
import de.umr.jepc.v2.provider.def.handler.StreamHandler;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Match;
import de.umr.lambda.rest.controller.common.response.JEPCQueryCollectingResponse;
import de.umr.lambda.rest.controller.common.response.JEPCQueryResponse;
import de.umr.lambda.rest.engine.attentionindex.MultiStreamATree;
import de.umr.lambda.rest.engine.util.JEPCRequestLogger;
import de.umr.lambda.rest.engine.util.JEPCSubscribeInfo;
import de.umr.lambda.rest.serialization.JEPCQueryCollectingResponseSerializer;
import de.umr.lambda.rest.serialization.JEPCQueryResponseSerializer;
import de.umr.lambda.rest.serialization.event.EventSerializer;
import de.umr.lambda.rest.serialization.event.GeoJsonEventSerializer;
import lombok.Getter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

public class JEPCEngine implements SchemaProvider, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(JEPCEngine.class);
    private final NativeBridgeFactory nativeBridgeFactory = new NativeBridgeFactory();
    private final EPBridge bridge = nativeBridgeFactory.createBridge();
    private final EPProvider provider = new DefaultEPProvider(bridge);
    private final FilterIndexEPProvider filterIndexEPProvider = new FilterIndexEPProvider(bridge);
    private final Map<String, StreamHandle> streams = new HashMap<>();
    private final Map<String, QueryHandle> queryHandles = new HashMap<>();
    private final Map<String, String> queryStrings = new HashMap<>();
    private final Map<String, Set<Pair<String, EventSink>>> subscriptions = new HashMap<>();
    private final Map<String, EPAHandler> queryToEPA = new HashMap<>();
    private final MultiStreamATree multiStreamATree = new MultiStreamATree();
    private final JEPCRequestLogger requestLogger;
    private final EventSchemaMatchMaker eventSchemaMatchMaker = new EventSchemaMatchMaker();

    public JEPCEngine(Path basePath) throws IOException, EPException {
        log.info("Starting JEPCEngine");
        this.requestLogger = new JEPCRequestLogger(basePath);
        if (!Files.exists(basePath)) {
            log.debug("Storage-Directory does not exist. Creating.");
            Files.createDirectories(basePath);
        } else {
            requestLogger.loadState(this);
        }
        log.info("Started JEPCEngine");
    }

    public EventSchema getEventSchemaOfTag(String tag){
        return multiStreamATree.getEventSchemaOfTag(tag);
    }

    public EventSchemaMatchMaker.PermuteAndProject extractPermuteAndProject(EventSchema source, EventSchema target){
        return eventSchemaMatchMaker.extractPermuteAndProject(source, target);
    }

    /**
     * Finds every registered raw stream whose schema can be permuted and projected onto {@code schema}
     * (e.g. a query's MATCH(...) schema), returning one {@link EventSchemaMatchMaker.PermuteAndProject}
     * per contributing stream.
     */
    public List<EventSchemaMatchMaker.PermuteAndProject> matchSchema(EventSchema schema) {
        return eventSchemaMatchMaker.matchSchema(schema);
    }

    @Override
    public EventSchema getSchema(String streamName) throws IllegalArgumentException {
        try {
            return provider.getStreamInfo(streamName.toUpperCase()).getSchema();
        } catch (NoSuchStreamException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private void assertStreamDoesNotExist(String name) {
        if (streams.containsKey(name.toUpperCase())) {
            throw new IllegalArgumentException(
                    "Cannot register consumer query: The name '" + name + "' already exists."
            );
        }
    }

    private void assertQueryDoesNotExist(String name) {
        if (queryHandles.containsKey(name.toUpperCase())) {
            throw new IllegalArgumentException(
                    "Cannot register consumer query: The name '" + name + "' already exists."
            );
        }
    }

    public String registerConsumer(String tag, String consumerQuery) throws IOException, EPException {
        String tagU = tag.toUpperCase();
        LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(consumerQuery, this);
        Match match = EPAUtil.findBaseMatch(logicalOperator);
        if(match == null){
            throw new IllegalArgumentException("No Match clause found.");
        }
        match.setName(tagU);
        EventSchema eventSchema = LogicalOperatorUtil.extractSchemaFromFromClause(logicalOperator);
        if (eventSchema == null)
            throw new IllegalArgumentException("Could not extract a schema from query: " + consumerQuery);

        assertStreamDoesNotExist(tagU);
        assertQueryDoesNotExist(tagU);
        EPA epa = new QueryCompiler().compile(logicalOperator);
        registerStreamTag(tagU, eventSchema);
        List<EventSchemaMatchMaker.PermuteAndProject> permuteAndProjects = eventSchemaMatchMaker.addTagAndMatch(tagU, eventSchema);
        multiStreamATree.addPermuteAndProjects(permuteAndProjects);
        Filter filter = EPAUtil.getFilterOfEPA(epa);
        if (filter != null) {
            Expression expression = filter.getCondition();
            multiStreamATree.addExpression(tagU, eventSchema, expression);
            if (epa instanceof Filter && epa.getInputEPAs() != null && epa.getInputEPAs()[0] instanceof Stream)
                epa = epa.getInputEPAs()[0];
            else
                EPAUtil.removeFilter(epa);
        } else {
            multiStreamATree.addExpression(tagU, eventSchema, new True());
        }
        Pair<EPAHandler, QueryHandle> pair = filterIndexEPProvider.createQueryNew(tagU, epa);
        QueryHandle queryHandle = pair._2;
        multiStreamATree.addEPA(tagU, pair._1);
        queryToEPA.put(tagU, pair._1);
        queryHandles.put(tagU, queryHandle);
        queryStrings.put(tagU, consumerQuery);
        requestLogger.putQuery(tagU, consumerQuery);
        return tagU;
    }

    public synchronized void registerStream(String name, EventSchema schema) throws EPException, IOException {
        String nameU = name.toUpperCase();
//        var streamHandle = provider.registerStream(nameU, schema);
        streams.put(nameU, null);
        requestLogger.putStream(nameU, schema);
        filterIndexEPProvider.registerStream(nameU, schema);
        List<EventSchemaMatchMaker.PermuteAndProject> permuteAndProjects = eventSchemaMatchMaker.addStreamAndMatch(nameU, schema);
        multiStreamATree.addPermuteAndProjects(permuteAndProjects);
    }

    public synchronized void registerStreamTag(String name, EventSchema schema) throws EPException, IOException {
        String nameU = name.toUpperCase();
//        var streamHandle = provider.registerStream(nameU, schema);
        streams.put(nameU, null);
        multiStreamATree.registerATree(schema);
        StreamHandler streamHandler = filterIndexEPProvider.registerStream(nameU, schema);
        streams.put(name, streamHandler);
    }

    public void pushEvent(String stream, Event event, long timestamp) {
        Object[] objects = new Object[event.getNumberOfAttributes()];
        for (int i = 0; i < objects.length; i++) {
            objects[i] = event.get(i);
        }
        streams.get(stream.toUpperCase()).pushEvent(objects, timestamp);
    }

    public void pushEvent(String stream, SystemTimeEvent event) {
        multiStreamATree.match(stream.toUpperCase(), event);
    }

    /** Query-index effectiveness: queries the ATree actually selected across all events so far. */
    public long getQueryIndexEvaluated()  { return multiStreamATree.getEvaluatedCumulative(); }
    /** Query-index effectiveness: brute-force baseline (every registered query, per event). */
    public long getQueryIndexConsidered() { return multiStreamATree.getConsideredCumulative(); }


    public synchronized void registerSink(String queryName, EventSink sink) throws NoSuchQueryException {
        String nameU = queryName.toUpperCase();
        if (queryToEPA.containsKey(nameU)) {
            filterIndexEPProvider.registerSink(queryHandles.get(nameU), sink);
        } else {
            provider.registerSink(queryHandles.get(nameU), sink);
        }
    }

    public synchronized void subscribeToPersistingSink(TransactionEngine.SingleThreadedPersistingEventSink sink, String name, String url, EventSchema eventSchema) throws NoSuchQueryException, IOException {
        String nameU = name.toUpperCase();
        sink.setDelegate(new URLSubscriberSink(nameU, eventSchema, url));
        filterIndexEPProvider.registerSink(queryHandles.get(nameU), sink);
        subscriptions.putIfAbsent(nameU, new HashSet<>());
        subscriptions.get(nameU).add(new Pair<>(url, sink));
        requestLogger.putSubscription(nameU, url, false, 1);
    }

    public synchronized void subscribe(String name, String url, boolean batchSink, int granularity) throws NoSuchQueryException, IOException {
        String nameU = name.toUpperCase();
        EventSink sink = batchSink
                ? new URLSubscriberCollectingSink(nameU, getSchemaOfQuery(nameU), url, granularity)
                : new URLSubscriberSink(nameU, getSchemaOfQuery(nameU), url);
        provider.registerSink(queryHandles.get(nameU), sink);
        subscriptions.putIfAbsent(nameU, new HashSet<>());
        subscriptions.get(nameU).add(new Pair<>(url, sink));
        requestLogger.putSubscription(nameU, url, batchSink, granularity);
    }


    public Set<String> getSubscriberUrls(String tag) {
        Set<Pair<String, EventSink>> subs = subscriptions.get(tag.toUpperCase());
        if (subs == null) return Collections.emptySet();
        Set<String> urls = new HashSet<>();
        for (Pair<String, EventSink> sub : subs) {
            urls.add(sub._1);
        }
        return urls;
    }


    public synchronized void removeConsumer(String tag) throws NoSuchQueryException, NoSuchStreamException, IOException {
        String tagU = tag.toUpperCase();
        if (!queryHandles.containsKey(tagU)) throw new NoSuchQueryException(tagU);
        subscriptions.remove(tagU);
        filterIndexEPProvider.removeQuery(queryHandles.get(tagU));
        filterIndexEPProvider.removeStream(streams.remove(tag));
        queryHandles.remove(tagU);
        queryStrings.remove(tagU);
        streams.remove(tagU);
        multiStreamATree.removeTag(tagU);
        eventSchemaMatchMaker.removeTag(tagU);
        requestLogger.deleteQuery(tagU);
        requestLogger.deleteStream(tagU);
        log.info("Removed consumer '{}'.", tagU);
    }


    public List<String> getContributingTagsForStream(String stream) {
        return eventSchemaMatchMaker.getContributingTags(stream);
    }

    public List<String> getContributingStreamsForTag(String tag) {
        return eventSchemaMatchMaker.getContributingStreams(tag);
    }

    public boolean streamExists(String streamName) {
        return streams.containsKey(streamName.toUpperCase());
    }

    public boolean queryExists(String queryName) {
        return queryHandles.containsKey(queryName.toUpperCase());
    }

    public Set<String> getStreamNames() {
        return streams.keySet();
    }

    public Map<String, String> getQueries() {
        return queryStrings;
    }

    public EventSchema getSchemaOfQuery(String queryName) {
        QueryHandle handle = queryHandles.get(queryName.toUpperCase());
        if (handle == null)
            throw new IllegalArgumentException("No query registered under '" + queryName + "'.");
        return handle.getOutputSchema();
    }


    public Optional<TimeWindowStatistics> getTimeWindowStatistics(String tag) throws NoSuchQueryException {
        String tagU = tag.toUpperCase();
        QueryHandle handle = queryHandles.get(tagU);
        if (handle == null) throw new NoSuchQueryException(tag);

        for (EPAHandler eh : (Query) handle) {
            EventChannel channel = eh.getResultChannel();
            if (channel instanceof OperatorNode) {
                NativeOperator operator = ((OperatorNode) channel).getOperator();
                if (operator instanceof NativeTimeWindow) {
                    NativeTimeWindow window = (NativeTimeWindow) operator;
                    return Optional.of(new TimeWindowStatistics(
                            window.getOooCounter(), window.getOooWindowCounter(), window.getTotalCounter()));
                }
            }
        }
        return Optional.empty();
    }


    public synchronized void removeStream(String streamName) throws NoSuchStreamException, IOException {
        String nameU = streamName.toUpperCase();
        if (!streams.containsKey(nameU)) throw new NoSuchStreamException(streamName);
//        provider.removeStream(streams.get(nameU));
        filterIndexEPProvider.removeStream(streamName);
        streams.remove(nameU);
        multiStreamATree.removeStream(nameU);
        eventSchemaMatchMaker.removeStream(nameU);
        requestLogger.deleteStream(nameU);
    }

    @Override
    public void close() {
        provider.destroy();
    }

    // -------------------------------------------------------------------------
    // Inner sink implementations
    // -------------------------------------------------------------------------

    private static class URLSubscriberSink implements EventSink {

        private final String queryName;
        private final EventSchema querySchema;
        private final String url;
        protected final ObjectMapper objectMapper;
        protected final RestTemplate restTemplate;

        public URLSubscriberSink(String queryName, EventSchema querySchema, String url) {
            this.queryName = queryName;
            this.querySchema = querySchema;
            this.url = url;
            this.restTemplate = new RestTemplate();
            boolean hasGeo = false;
            int featureIndex = 0;
            for (int i = 0; i < querySchema.getNumAttributes(); i++) {
                if (querySchema.getAttribute(i).getType() == Attribute.DataType.GEOMETRY) {
                    hasGeo = true;
                    featureIndex = i;
                    break;
                }
            }
            this.objectMapper = new ObjectMapper()
                    .registerModule(hasGeo ? new SimpleModule("GeoJsonSerializer")
                            .addSerializer(Event.class, new GeoJsonEventSerializer(querySchema, featureIndex))
                            : new SimpleModule("EventSerializer")
                                    .addSerializer(Event.class, new EventSerializer(querySchema)))
                    .registerModule(new SimpleModule("JEPCQueryResponseSerializer")
                            .addSerializer(JEPCQueryResponse.class, new JEPCQueryResponseSerializer()));
        }

        public String getUrl() {
            return url;
        }

        @Override
        public void receiveEvent(Event event) {
            try {
                var response = new JEPCQueryResponse(queryName, event, querySchema);
                HttpHeaders httpHeader = new HttpHeaders();
                httpHeader.setContentType(MediaType.APPLICATION_JSON);
                httpHeader.setAccessControlRequestMethod(HttpMethod.POST);
                HttpEntity<String> request = new HttpEntity<>(objectMapper.writeValueAsString(response), httpHeader);
                log.debug("Subscribe response {}", request);
                restTemplate.postForObject(url, request, String.class);
            } catch (JsonProcessingException e) {
                log.error("Failed to serialize event for query '{}' to URL '{}'.", queryName, url, e);
            }
        }
    }

    private static class URLSubscriberCollectingSink extends URLSubscriberSink {

        private long currentTime = Long.MIN_VALUE;
        private final List<Event> events = new ArrayList<>();
        @Getter
        private final int granularity;
        private final String queryName;
        private final EventSchema querySchema;

        public URLSubscriberCollectingSink(String queryName, EventSchema querySchema, String url, int granularity) {
            super(queryName, querySchema, url);
            this.queryName = queryName;
            this.querySchema = querySchema;
            this.granularity = granularity;
            // replace the parent's objectMapper with one using the collecting-response serializer
            objectMapper.registerModule(new SimpleModule("JEPCQueryCollectingResponseSerializer")
                    .addSerializer(JEPCQueryCollectingResponse.class, new JEPCQueryCollectingResponseSerializer()));
        }

        @Override
        public void receiveEvent(Event event) {
            if (!events.isEmpty() && event.getT1() - currentTime >= granularity) {
                flush();
                currentTime = event.getT1();
            } else if (events.isEmpty()) {
                currentTime = event.getT1();
            }
            events.add(event);
        }

        private void flush() {
            try {
                var response = new JEPCQueryCollectingResponse(queryName, events, querySchema);
                HttpHeaders httpHeader = new HttpHeaders();
                httpHeader.setContentType(MediaType.APPLICATION_JSON);
                httpHeader.setAccessControlRequestMethod(HttpMethod.POST);
                HttpEntity<String> request = new HttpEntity<>(objectMapper.writeValueAsString(response), httpHeader);
                log.debug("Subscribe response {}", request);
                restTemplate.postForObject(getUrl(), request, String.class);
                events.clear();
            } catch (JsonProcessingException e) {
                log.error("Failed to serialize batch for query '{}' to URL '{}'.", queryName, getUrl(), e);
            }
        }
    }
}

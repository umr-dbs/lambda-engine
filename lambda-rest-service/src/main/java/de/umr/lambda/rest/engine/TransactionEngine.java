package de.umr.lambda.rest.engine;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.cursor.impl.FilterCursor;
import de.umr.chronicledb.common.query.cursor.impl.MapperCursor;
import de.umr.chronicledb.common.query.range.Range;
import de.umr.chronicledb.event.store.snapshot.SystemTimeSequenceLong;
import de.umr.chronicledb.event.store.snapshot.SystemTimeSequenceProvider;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.impl.SystemTimeEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.logical.True;
import de.umr.jepc.v2.api.EPProvider;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Filter;
import de.umr.jepc.v2.api.provider.EventSink;
import de.umr.jepc.v2.api.provider.ExternalStreamHandle;
import de.umr.jepc.v2.api.provider.NoSuchQueryException;
import de.umr.jepc.v2.api.provider.NoSuchStreamException;
import de.umr.jepc.v2.api.provider.QueryHandle;
import de.umr.jepc.v2.api.util.CollectingSink;
import de.umr.jepc.v2.bridges.nat.NativeBridge;
import de.umr.jepc.v2.provider.def.DefaultEPProvider;
import de.umr.jepc.v2.provider.def.util.GeoMapper;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Match;
import de.umr.lambda.rest.controller.common.response.VerifyResponse;
import de.umr.lambda.rest.engine.attentionindex.ATree;
import de.umr.lambda.rest.engine.util.PriorityPeekCursor;
import lombok.Getter;
import lombok.Setter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Stream;

@Getter
public class TransactionEngine implements SchemaProvider, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TransactionEngine.class);

    private static final String CREATE_OPERATION = "CREATE";
    private static final String REMOVE_OPERATION = "REMOVE";
    private static final String SYSTEM_TIME_START = "SYSTEMTIMESTART";
    private static final String SYSTEM_TIME_END = "SYSTEMTIMEEND";


    private static final String CONTRIBUTE_QUERY = "CONTRIBUTE_";
    private static final EventSchema CONTRIBUTE_QUERY_SCHEMA = new EventSchema(
            new Attribute("STREAM", Attribute.DataType.STRING),
            new Attribute("OPERATION", Attribute.DataType.STRING)
    );

    private static final String ADJUST_QUERY = "ADJUST_";
    private static final EventSchema ADJUST_QUERY_SCHEMA = new EventSchema(
            new Attribute("OLD_QUERY", Attribute.DataType.STRING),
            new Attribute("NEW_QUERY", Attribute.DataType.STRING)
    );

    // CONTRIBUTE_<tag> streams all share CONTRIBUTE_QUERY_SCHEMA, and ADJUST_<tag> streams all share
    // ADJUST_QUERY_SCHEMA, so every such stream is co-located as a member of one shared clustered index
    // (a single on-disk AbstractFrugalListEventStore) instead of getting its own individual store.
    private static final String CONTRIBUTE_INDEX = "CONTRIBUTE_INDEX";
    private static final String ADJUST_INDEX = "ADJUST_INDEX";

    static final String CONSUMER_QUERY_STREAM = "CONSUMERQUERIES";
    static final EventSchema CONSUMER_QUERY_SCHEMA = new EventSchema(
            new Attribute("TAG", Attribute.DataType.STRING),
            new Attribute("QUERY", Attribute.DataType.STRING),
            new Attribute("OPERATION", Attribute.DataType.STRING)
    );

    static final String ALL_STREAMS = "ALLSTREAMS";
    static final EventSchema ALL_STREAMS_SCHEMA = new EventSchema(
            new Attribute("NAME", Attribute.DataType.STRING),
            new Attribute("SCHEMA", Attribute.DataType.STRING),
            new Attribute("OPERATION", Attribute.DataType.STRING)
    );

    private final ChronicleEngine chronicleEngine;
    private final JEPCEngine jepcEngine;
    private final Path basePath;
    private static final String TXID_FILE_NAME = "txid.txt";

    /**
     * Every event this engine hands to the ChronicleEngine is logged here first.
     */
    private final TransactionWal wal;

    /**
     * The per-tag result sinks, so a caller can attach its own in-process delegate (see
     * {@link #setResultDelegate(String, EventSink)}) to observe a query's results live.
     */
    private final Map<String, SingleThreadedPersistingEventSink> resultSinks = new HashMap<>();
    private final SystemTimeSequenceProvider systemTimeSequenceProvider = new SystemTimeSequenceLong();

    public TransactionEngine(String basePath, ChronicleEngine chronicleEngine, JEPCEngine jepcEngine) throws IOException {
        this.chronicleEngine = chronicleEngine;
        this.jepcEngine = jepcEngine;
        this.basePath = Paths.get(basePath);
        final Path txidFile = this.basePath.resolve(TXID_FILE_NAME);

        if (!Files.exists(this.basePath)) {
            log.debug("Storage-Directory does not exist. Creating.");
            Files.createDirectories(this.basePath);
        }

        if (Files.exists(txidFile)) {
            try (Stream<String> lines = Files.lines(txidFile)) {
                long recovered = lines
                        .findFirst()
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .map(Long::parseLong)
                        .orElse(0L);
                systemTimeSequenceProvider.loadSystemTimeSequence(recovered);
                log.info("Recovered systemTimeSequence={} from '{}'.", recovered, txidFile);
            }
        } else {
            Files.createFile(txidFile);
        }

        this.wal = new TransactionWal(this.basePath, chronicleEngine);

        if (!chronicleEngine.streamExists(CONSUMER_QUERY_STREAM)) {
            chronicleEngine.registerStream(CONSUMER_QUERY_STREAM, CONSUMER_QUERY_SCHEMA);
            log.info("Registered fixed consumer-query stream '{}' in ChronicleEngine.", CONSUMER_QUERY_STREAM);
        }
        if (!chronicleEngine.streamExists(ALL_STREAMS)) {
            chronicleEngine.registerStream(ALL_STREAMS, ALL_STREAMS_SCHEMA);
            log.info("Registered fixed stream '{}' in ChronicleEngine.", ALL_STREAMS);
        }
    }

    private static String contributeStreamName(String tag) {
        return CONTRIBUTE_QUERY + tag.toUpperCase();
    }

    private static String adjustStreamName(String tag) {
        return ADJUST_QUERY + tag.toUpperCase();
    }

    private void registerContributeStream(String tagU) throws IOException {
        String streamName = contributeStreamName(tagU);
        if (chronicleEngine.clusteredIndexExists(CONTRIBUTE_INDEX)) {
            chronicleEngine.addStreamToClusteredIndex(CONTRIBUTE_INDEX, streamName);
        } else {
            chronicleEngine.registerClusteredIndex(CONTRIBUTE_INDEX, Collections.singletonList(streamName), CONTRIBUTE_QUERY_SCHEMA);
        }
    }

    private void registerAdjustStream(String tagU) throws IOException {
        String streamName = adjustStreamName(tagU);
        if (chronicleEngine.clusteredIndexExists(ADJUST_INDEX)) {
            chronicleEngine.addStreamToClusteredIndex(ADJUST_INDEX, streamName);
        } else {
            chronicleEngine.registerClusteredIndex(ADJUST_INDEX, Collections.singletonList(streamName), ADJUST_QUERY_SCHEMA);
        }
    }

    /**
     * Write-ahead-logs {@code event} and only then applies it to the ChronicleEngine. Every write this
     * engine performs on the ChronicleEngine goes through here; the metadata writes (contributing
     * streams, consumer queries, query adjustments) are single events and are therefore logged one by
     * one, whereas {@link #batchInsert(List, List)} logs a whole batch at once.
     */
    private void pushLogged(String streamName, Event event, long systemTime) throws IOException {
        wal.log(streamName, event, systemTime);
        chronicleEngine.pushEventWithSystemTime(streamName, event, systemTime);
    }

    private void pushContributeEvent(String tag, String streamName, String operation) throws IOException {
        long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
        pushLogged(
                contributeStreamName(tag),
                new SimpleEvent(new Object[]{streamName, operation}, System.currentTimeMillis()),
                systemTime
        );
    }

    public synchronized void registerStream(String name, EventSchema schema) throws EPException, IOException {
        registerStream(name, schema, Compression.LZ4);
    }

    public synchronized void registerStream(String name, EventSchema schema, Compression compression) throws EPException, IOException {
        long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
        jepcEngine.registerStream(name, schema);
        chronicleEngine.registerStream(name, schema, compression);
        pushLogged(ALL_STREAMS, new SimpleEvent(new Object[]{name, schema.toString(), CREATE_OPERATION}, System.currentTimeMillis()), systemTime);
        for (String tag : jepcEngine.getContributingTagsForStream(name)) {
            if (chronicleEngine.streamExists(contributeStreamName(tag)))
                pushContributeEvent(tag.toUpperCase(), name.toUpperCase(), CREATE_OPERATION);
        }
        log.info("Registered stream '{}' with compression={} in both engines.", name, compression);
    }

    /**
     * Registers a FrugalSkipList-backed clustered index for the given streams.
     * All streams share {@code schema} and are co-located on disk under a single index.
     * Each stream is also registered in JEPCEngine so events can be pushed to it.
     */
    public synchronized void registerClusteredIndex(String indexName, List<String> streamNames, EventSchema schema) throws EPException, IOException {
        registerClusteredIndex(indexName, streamNames, schema, Compression.LZ4);
    }

    public synchronized void registerClusteredIndex(String indexName, List<String> streamNames, EventSchema schema, Compression compression) throws EPException, IOException {
        for (String streamName : streamNames) {
            jepcEngine.registerStream(streamName, schema);
        }
        chronicleEngine.registerClusteredIndex(indexName, streamNames, schema, compression);
        for (String streamName : streamNames) {
            long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
            pushLogged(
                    ALL_STREAMS,
                    new SimpleEvent(new Object[]{streamName, schema.toString(), CREATE_OPERATION}, System.currentTimeMillis()),
                    systemTime
            );
            for (String tag : jepcEngine.getContributingTagsForStream(streamName)) {
                if (chronicleEngine.streamExists(contributeStreamName(tag)))
                    pushContributeEvent(tag.toUpperCase(), streamName.toUpperCase(), CREATE_OPERATION);
            }
        }
        log.info("Registered clustered index '{}' for streams {} with compression={} in both engines.", indexName, streamNames, compression);
    }

    public synchronized void removeStream(String name) throws NoSuchStreamException, IOException {
        if (!jepcEngine.streamExists(name) || !chronicleEngine.streamExists(name))
            throw new IllegalArgumentException("No stream with name: " + name + " registered.");
        for (String tag : jepcEngine.getContributingTagsForStream(name)) {
            if (chronicleEngine.streamExists(contributeStreamName(tag)))
                pushContributeEvent(tag, name.toUpperCase(), REMOVE_OPERATION);
        }
        long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
        jepcEngine.removeStream(name);
        chronicleEngine.removeStream(name);
        pushLogged(ALL_STREAMS, new SimpleEvent(new Object[]{name, "", REMOVE_OPERATION}, System.currentTimeMillis()), systemTime);
        // A stream registered under this name later is a different stream with a possibly different
        // schema, so it must not inherit this one's WAL stream id.
        wal.forget(name);
    }

    public VerifyResponse verify(String tag, long systemTime) throws IOException {
        String tagU = tag.toUpperCase();
        Cursor<Event> cur = chronicleEngine.queryStreamInRange(tagU, systemTime, systemTime);
        cur.open();
        Event event = cur.hasNext() ? cur.next() : null;
        if (event == null)
            throw new IllegalArgumentException("Mismatch in tag and system time.");
        int numAttributes = event.getNumberOfAttributes();
        long systemTimeStart = event.get(numAttributes - 2, Long.class);
        long systemTimeEnd = event.get(numAttributes - 1, Long.class);

        Set<String> contributingStreams = resolveContributingStreams(tagU, systemTimeStart, systemTimeEnd);

        String query = jepcEngine.getQueries().get(tagU);
        LogicalOperator operator = EPQueryCompiler.compileQuery(query, this);

        QueryCompiler queryCompiler = new QueryCompiler();
        EPA epa = queryCompiler.compile(operator);

        Match baseMatch = EPAUtil.findBaseMatch(operator);
        EventSchema matchSchema = baseMatch != null ? baseMatch.getSchema() : jepcEngine.getEventSchemaOfTag(tagU);

        Filter filter = EPAUtil.getFilterOfEPA(epa);
        Expression expression;
        if (filter == null || !isFilterCompatibleWithSchema(filter, matchSchema)) {
            expression = new True();
        } else {
            expression = filter.getCondition();
        }
        ATree aTree = new ATree(matchSchema);
        aTree.insert(expression, tagU);

        List<VerifyResponse.StreamEntry> entries = new ArrayList<>();
        for (String stream : contributingStreams) {
            EventSchema schema = chronicleEngine.getSchema(stream);
            EventSchemaMatchMaker.PermuteAndProject permuteAndProject = jepcEngine.extractPermuteAndProject(schema, matchSchema);
            Cursor<Event> cCur = chronicleEngine.queryStreamInRange(stream, systemTimeStart, systemTimeEnd);
            FilterCursor<Event> filterCursor = new FilterCursor<>(cCur, e -> aTree.matchFast(permuteAndProject.permuteAndProject(e)).hasNext());
            filterCursor.open();
            List<Event> matching = new ArrayList<>();
            while (filterCursor.hasNext())
                matching.add(filterCursor.next());
            entries.add(new VerifyResponse.StreamEntry(stream, matching, schema));
        }
        return new VerifyResponse(entries);
}


/**
 * "What-if" mechanic: compiles {@code queryString} into a fresh, ad-hoc query and replays into its
 * MATCH(...) clause every event with systemtime within {@code systemTimeInterval} from every stream
 * whose schema can be permuted and projected onto that MATCH schema — exactly the mechanism
 * {@link JEPCEngine} uses to determine which raw streams contribute to a real consumer registration.
 * Only those contributing streams are considered. Their events are permuted/projected onto the MATCH
 * schema and injected, all through the single {@link ExternalStreamHandle} backing that MATCH clause,
 * in increasing systemtime order — via a lazily-merged cursor rather than a fully materialized and
 * sorted list, so memory use stays bounded by the currently-peeked head of each contributing stream.
 * The events the query produces as a result are returned. Nothing is persisted; this has no effect on
 * the engine's real state.
 */
/**
 * The result of an ad-hoc {@link #query(String, long, long) query}: the events the query produced,
 * together with the schema those events conform to.
 */
public static final class QueryResult {

    private final List<Event> events;
    private final EventSchema schema;

    QueryResult(List<Event> events, EventSchema schema) {
        this.events = events;
        this.schema = schema;
    }

    public List<Event> getEvents() {
        return events;
    }

    public EventSchema getSchema() {
        return schema;
    }


    public boolean isEmpty() {
        return events.isEmpty();
    }
}


public QueryResult query(String queryString, long systemTimeStart, long systemTimeEnd)
        throws IOException, EPException {

    if (systemTimeStart > systemTimeEnd)
        throw new IllegalArgumentException(
                "Empty system time interval: [" + systemTimeStart + ", " + systemTimeEnd + "].");

    LogicalOperator operator = EPQueryCompiler.compileQuery(queryString, this);
    EPA epa = new QueryCompiler().compile(operator);

    Set<String> sourceNames = new LinkedHashSet<>();
    collectStreamNames(epa, sourceNames);
    if (sourceNames.isEmpty())
        throw new IllegalArgumentException("Query does not reference any stream: " + queryString);
    if (sourceNames.size() > 1)
        throw new IllegalArgumentException("Found more than one stream name: Joins are currently not implemented.");
    for (String name : sourceNames) {
        if (!chronicleEngine.streamExists(name))
            throw new IllegalArgumentException("No such stream: '" + name + "'.");
    }

    EPProvider epProvider = new DefaultEPProvider(new NativeBridge());
    CollectingSink sink = new CollectingSink();
    EventSchema outputSchema;
    String name = sourceNames.stream().findFirst().get();
    try {
        ExternalStreamHandle handle =
                epProvider.registerExternalStream(name, chronicleEngine.getSchema(name));

        QueryHandle queryHandle = epProvider.createQuery("adHocQuery", epa);
        epProvider.registerSink(queryHandle, sink);
        outputSchema = queryHandle.getOutputSchema();

        // Push the scanned slice through the operator tree; the sink collects what comes out.
        try (Cursor<Event> raw =
                     chronicleEngine.queryStreamInRange(name, systemTimeStart, systemTimeEnd)) {
            raw.open();
            while (raw.hasNext())
                handle.pushEvent(raw.next());
        }
    } finally {
        epProvider.destroy(true);
    }

    log.info("Ad-hoc query over [{}, {}] scanned {} and produced {} event(s).",
            systemTimeStart, systemTimeEnd, sourceNames, sink.getEvents().size());

    return new QueryResult(sink.getEvents(), outputSchema);
}

/**
 * Collects the names of every {@code Stream} leaf in the graph, following all inputs.
 */
private static void collectStreamNames(EPA epa, Set<String> out) {
    if (epa == null)
        return;
    if (epa instanceof de.umr.jepc.v2.api.epa.Stream) {
        out.add(((de.umr.jepc.v2.api.epa.Stream) epa).getName().toUpperCase());
        return;
    }
    for (EPA input : epa.getInputEPAs())
        collectStreamNames(input, out);
}

public List<Event> whatIf(String queryString, Range<Long> systemTimeInterval) throws IOException, EPException {
    LogicalOperator operator = EPQueryCompiler.compileQuery(queryString, this);

    Match baseMatch = EPAUtil.findBaseMatch(operator);
    if (baseMatch == null)
        throw new IllegalArgumentException("Query does not contain a MATCH clause.");
    String matchStreamName = baseMatch.getName().toUpperCase();
    baseMatch.setName(matchStreamName);
    EventSchema matchSchema = baseMatch.getSchema();

    EPA epa = new QueryCompiler().compile(operator);

    List<EventSchemaMatchMaker.PermuteAndProject> contributions = jepcEngine.matchSchema(matchSchema);
    if (contributions.isEmpty())
        return Collections.emptyList();

    List<Cursor<Event>> perStreamCursors = new ArrayList<>();
    for (EventSchemaMatchMaker.PermuteAndProject contribution : contributions) {
        Cursor<Event> raw = chronicleEngine.queryStreamInRange(
                contribution.getStream(), systemTimeInterval.getLower(), systemTimeInterval.getUpper());
        perStreamCursors.add(new MapperCursor<>(raw, contribution::permuteAndProject));
    }

    EPProvider epProvider = new DefaultEPProvider(new NativeBridge());
    try {
        ExternalStreamHandle matchHandle = epProvider.registerExternalStream(matchStreamName, matchSchema);

        CollectingSink sink = new CollectingSink();
        QueryHandle queryHandle = epProvider.createQuery("whatIf", epa);
        epProvider.registerSink(queryHandle, sink);

        try (Cursor<Event> merged = new PriorityPeekCursor<>(
                perStreamCursors, Comparator.comparingLong(Event::getStartingSystemTime))) {
            merged.open();
            while (merged.hasNext()) {
                matchHandle.pushEvent(merged.next());
            }
        }

        return sink.getEvents();
    } finally {
        epProvider.destroy(false);
    }
}


private static boolean isFilterCompatibleWithSchema(Filter filter, EventSchema schema) {
    try {
        java.util.Set<String> vars = collectVariables(filter.getCondition());
        for (String var : vars) {
            boolean found = false;
            for (int i = 0; i < schema.getNumAttributes(); i++) {
                if (schema.getAttribute(i).getName().equalsIgnoreCase(var)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    } catch (Exception e) {
        return false;
    }
}

private static java.util.Set<String> collectVariables(Expression expr) {
    java.util.Set<String> vars = new java.util.HashSet<>();
    collectVariablesRec(expr, vars);
    return vars;
}

private static void collectVariablesRec(Expression expr, java.util.Set<String> vars) {
    if (expr == null) return;
    if (expr instanceof de.umr.expressions.definition.atomic.Variable) {
        vars.add(((de.umr.expressions.definition.atomic.Variable) expr).getName());
        return;
    }
    for (Expression child : expr.getChildExpressions()) {
        collectVariablesRec(child, vars);
    }
}


private Set<String> resolveContributingStreams(String tag, long systemTimeStart, long systemTimeEnd) throws IOException {
    Cursor<Event> contributeCur = chronicleEngine.queryStreamInRange(
            contributeStreamName(tag), Long.MIN_VALUE, systemTimeEnd);
    contributeCur.open();

    Set<String> streams = new HashSet<>();

    while (contributeCur.hasNext()) {
        Event e = contributeCur.next();
        String streamName = e.get(0, String.class);
        String operation = e.get(1, String.class);
        long sysTime = e.getStartingSystemTime();

        if (CREATE_OPERATION.compareTo(operation) == 0) {
            if (sysTime <= systemTimeEnd)
                streams.add(streamName);
        } else if (REMOVE_OPERATION.compareTo(operation) == 0) {
            if (sysTime < systemTimeStart) {
                streams.remove(streamName);
            }
        }
    }
    return streams;
}

public synchronized void subscribe(String tag, String query, String url) throws EPException, IOException {
    LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(query, this);
    Match match = EPAUtil.findBaseMatch(logicalOperator);
    String tagU = tag.toUpperCase();
    if (match == null) {
        throw new IllegalArgumentException("Query does not contain a MATCH clause.");
    }
    match.setName(tag);
    EventSchema eventSchema = LogicalOperatorUtil.extractSchemaFromFromClause(logicalOperator);
    if (eventSchema == null) throw new IllegalArgumentException("Could not extract a schema from query: " + query);


    if (chronicleEngine.streamExists(tagU) || jepcEngine.streamExists(tagU) || jepcEngine.queryExists(tagU)) {
        throw new IllegalArgumentException("Identification '" + tagU + "' is already taken.");
    }

    EventSchema queryOutputSchema = logicalOperator.getSchema();
    EventSchema persistSchema = buildPersistSchema(queryOutputSchema);
    chronicleEngine.registerStream(tagU, persistSchema);
    registerContributeStream(tagU);

    try {
        registerConsumer(tagU, query);
    } catch (Exception e) {
        try {
            chronicleEngine.removeStream(tagU);
            chronicleEngine.removeStream(contributeStreamName(tagU));
        } catch (Exception re) {
            log.warn("Rollback of chronicle streams for '{}' failed.", tagU, re);
        }
        throw e;
    }

    for (String stream : jepcEngine.getContributingStreamsForTag(tagU)) {
        pushContributeEvent(tagU, stream.toUpperCase(), CREATE_OPERATION);
    }

    SingleThreadedPersistingEventSink sink = new SingleThreadedPersistingEventSink(chronicleEngine, wal, systemTimeSequenceProvider, tagU);
    try {
        jepcEngine.subscribeToPersistingSink(sink, tagU, url, queryOutputSchema);
    } catch (Exception e) {
        try {
            chronicleEngine.removeStream(tagU);
        } catch (Exception re) {
            log.warn("Rollback of chronicle stream '{}' failed.", tagU, re);
        }
        throw e;
    }
    resultSinks.put(tagU, sink);

    log.info("Subscribed consumer '{}' with URL '{}'.", tagU, url);
}

/**
 * Attaches an in-process {@link EventSink} that receives {@code tag}'s query results as they are
 * produced (in addition to them being persisted, which happens first and is unaffected). Replaces
 * the default URL subscriber delegate. Pass {@code null} to detach.
 * <p>
 * The delegate is invoked on whichever thread produced the result (i.e. the thread calling
 * {@link #pushEvent}), so it must return quickly and must not block.
 */
public synchronized void setResultDelegate(String tag, EventSink delegate) {
    String tagU = tag.toUpperCase();
    SingleThreadedPersistingEventSink sink = resultSinks.get(tagU);
    if (sink == null)
        throw new IllegalArgumentException("No subscription with tag '" + tagU + "' registered.");
    sink.setDelegate(delegate);
}

public synchronized void unsubscribe(String tag) throws Exception {
    String tagU = tag.toUpperCase();
    if (!jepcEngine.queryExists(tagU))
        throw new IllegalArgumentException("No subscription with tag '" + tagU + "' registered.");
    jepcEngine.removeConsumer(tagU);
    long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
    pushLogged(
            CONSUMER_QUERY_STREAM,
            new SimpleEvent(new Object[]{tagU, "", REMOVE_OPERATION}, System.currentTimeMillis()),
            systemTime
    );
    log.info("Unsubscribed consumer '{}' and persisted REMOVE to '{}' at systemTime={}.", tagU, CONSUMER_QUERY_STREAM, systemTime);
}

/**
 * Replaces the query behind an already-registered {@code tag} with {@code newQuery}, without removing
 * the tag itself. The old query is fully torn down from every active data structure it participates in
 * (the attention-index tree, {@code MultiStreamATree}, {@code EventSchemaMatchMaker}, and the live
 * operator network), then the new query is compiled and wired up in its place. Existing URL
 * subscribers are preserved and reattached to the new query. The tag's own persisted output stream is
 * recreated to match the new query's output schema (its prior contents are not carried over — a
 * changed query computes different results, so its old output is no longer meaningful). Every
 * adjustment is appended, in order, to a dedicated {@code ADJUST_<TAG>} stream recording the old and
 * new query text, so the history of changes to a tag can be inspected later.
 */
public synchronized void adjustTag(String tag, String newQuery) throws Exception {
    String tagU = tag.toUpperCase();
    if (!jepcEngine.queryExists(tagU))
        throw new IllegalArgumentException("No subscription with tag '" + tagU + "' registered.");

    LogicalOperator newLogicalOperator = EPQueryCompiler.compileQuery(newQuery, this);
    Match newMatch = EPAUtil.findBaseMatch(newLogicalOperator);
    if (newMatch == null)
        throw new IllegalArgumentException("Query does not contain a MATCH clause.");
    newMatch.setName(tagU);
    EventSchema newFromSchema = LogicalOperatorUtil.extractSchemaFromFromClause(newLogicalOperator);
    if (newFromSchema == null)
        throw new IllegalArgumentException("Could not extract a schema from query: " + newQuery);

    String oldQuery = jepcEngine.getQueries().get(tagU);
    Set<String> oldContributingStreams = new HashSet<>(jepcEngine.getContributingStreamsForTag(tagU));
    Set<String> preservedUrls = jepcEngine.getSubscriberUrls(tagU);

    jepcEngine.removeConsumer(tagU);
    //chronicleEngine.removeStream(tagU);

    EventSchema newQueryOutputSchema = newLogicalOperator.getSchema();
    EventSchema newPersistSchema = buildPersistSchema(newQueryOutputSchema);
    //chronicleEngine.registerStream(tagU, newPersistSchema);

    try {
        jepcEngine.registerConsumer(tagU, newQuery);
    } catch (Exception e) {
        try {
            chronicleEngine.removeStream(tagU);
        } catch (Exception re) {
            log.warn("Rollback of chronicle stream '{}' failed.", tagU, re);
        }
        throw e;
    }

    Set<String> newContributingStreams = new HashSet<>(jepcEngine.getContributingStreamsForTag(tagU));
    for (String stream : newContributingStreams) {
        if (!oldContributingStreams.contains(stream)) {
            pushContributeEvent(tagU, stream, CREATE_OPERATION);
        }
    }
    for (String stream : oldContributingStreams) {
        if (!newContributingStreams.contains(stream)) {
            pushContributeEvent(tagU, stream, REMOVE_OPERATION);
        }
    }

    // Re-attach any in-process result delegate so an adjust does not silently detach it.
    SingleThreadedPersistingEventSink previousSink = resultSinks.get(tagU);
    EventSink preservedDelegate = previousSink == null ? null : previousSink.getDelegate();
    for (String url : preservedUrls) {
        SingleThreadedPersistingEventSink sink = new SingleThreadedPersistingEventSink(chronicleEngine, wal, systemTimeSequenceProvider, tagU);
        jepcEngine.subscribeToPersistingSink(sink, tagU, url, newQueryOutputSchema);
        if (preservedDelegate != null) sink.setDelegate(preservedDelegate);
        resultSinks.put(tagU, sink);
    }

    if (!chronicleEngine.streamExists(adjustStreamName(tagU))) {
        registerAdjustStream(tagU);
    }
    long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
    pushLogged(
            adjustStreamName(tagU),
            new SimpleEvent(new Object[]{oldQuery, newQuery}, System.currentTimeMillis()),
            systemTime
    );

    log.info("Adjusted tag '{}': replaced query.", tagU);
}

/**
 * Returns the out-of-order/total statistics of {@code tag}'s query, if its operator chain contains a
 * {@link de.umr.jepc.v2.bridges.nat.epa.impl.window.NativeTimeWindow} (i.e. it has a
 * {@code WINDOW(TIME ...)} clause). Returns {@link Optional#empty()} if the query has no time window.
 */
public Optional<TimeWindowStatistics> getTimeWindowStatistics(String tag) throws NoSuchQueryException {
    return jepcEngine.getTimeWindowStatistics(tag);
}

private static EventSchema buildPersistSchema(EventSchema eventSchema) {
    Attribute[] attributes = new Attribute[eventSchema.getNumAttributes() + 2];
    for (int i = 0; i < eventSchema.getNumAttributes(); i++) {
        attributes[i] = eventSchema.getAttribute(i).copy();
    }
    attributes[attributes.length - 2] = new Attribute(SYSTEM_TIME_START, Attribute.DataType.LONG);
    attributes[attributes.length - 1] = new Attribute(SYSTEM_TIME_END, Attribute.DataType.LONG);
    return new EventSchema(attributes);
}

private synchronized void registerConsumer(String tag, String consumerQuery) throws IOException, EPException {
    String returnedTag = jepcEngine.registerConsumer(tag, consumerQuery);
    long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
    pushLogged(
            CONSUMER_QUERY_STREAM,
            new SimpleEvent(new Object[]{returnedTag, consumerQuery, CREATE_OPERATION}, System.currentTimeMillis()),
            systemTime
    );
    log.info("Registered consumer '{}' and persisted to '{}' at systemTime={}.", returnedTag, CONSUMER_QUERY_STREAM, systemTime);
}

/**
 * Query-index effectiveness: queries the ATree actually selected (dispatched) across all events.
 */
public long getQueryIndexEvaluated() {
    return jepcEngine.getQueryIndexEvaluated();
}

/**
 * Query-index effectiveness: brute-force baseline (every registered query, per event).
 */
public long getQueryIndexConsidered() {
    return jepcEngine.getQueryIndexConsidered();
}

public void pushEvent(String streamName, Event event) {
    long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();
    try {
        wal.log(streamName, event, systemTime);
    } catch (IOException e) {
        throw new UncheckedIOException("Could not write-ahead-log event for stream '" + streamName + "'.", e);
    }
    chronicleEngine.pushEventWithSystemTime(streamName, event, systemTime);
    jepcEngine.pushEvent(streamName.toUpperCase(), toSystemTimeEvent(event, systemTime));
}

/**
 * Inserts a whole batch of events, each into the stream at the same position of
 * {@code streamNames}. The complete batch is write-ahead-logged (and made durable) first, and only
 * then applied — in the given order — to the ChronicleEngine and the JEPCEngine.
 *
 * @param streamNames The target stream of every event, in the same order as {@code events}.
 * @param events      The events to insert.
 * @throws IllegalArgumentException If the two lists differ in size.
 */
public void batchInsert(List<String> streamNames, List<Event> events) throws IOException {
    if (streamNames.size() != events.size())
        throw new IllegalArgumentException("Got " + streamNames.size() + " stream name(s) for " + events.size() + " event(s).");

    List<TransactionWal.Entry> batch = new ArrayList<>(events.size());
    for (int i = 0; i < events.size(); i++) {
        batch.add(new TransactionWal.Entry(
                streamNames.get(i), events.get(i), systemTimeSequenceProvider.getNextSystemTimeSequence()));
    }

    wal.logBatch(batch);

    for (TransactionWal.Entry entry : batch) {
        chronicleEngine.pushEventWithSystemTime(entry.getStreamName(), entry.getEvent(), entry.getSystemTime());
        jepcEngine.pushEvent(entry.getStreamName(), toSystemTimeEvent(entry.getEvent(), entry.getSystemTime()));
    }
}

private static SystemTimeEvent toSystemTimeEvent(Event event, long systemTime) {
    Object[] payload = new Object[event.getNumberOfAttributes()];
    for (int i = 0; i < payload.length; i++) {
        payload[i] = event.get(i);
    }
    return new SystemTimeEvent(payload, event.getT1(), event.getT2(), systemTime);
}

public long getEventCount(String streamName) throws IOException {
    return chronicleEngine.getStreamInfo(streamName.toUpperCase()).getEventCount();
}

@Override
public EventSchema getSchema(String s) throws IllegalArgumentException {
    return chronicleEngine.getSchema(s);
}

@Override
public void close() throws Exception {
    Exception firstException = null;

    try {
        jepcEngine.close();
    } catch (Exception e) {
        firstException = e;
        log.error("Error closing JEPCEngine.", e);
    }

    boolean chronicleClosed = false;
    try {
        chronicleEngine.close();
        chronicleClosed = true;
    } catch (Exception e) {
        if (firstException == null) firstException = e;
        else firstException.addSuppressed(e);
        log.error("Error closing ChronicleEngine.", e);
    }

    // Once the ChronicleEngine closed cleanly everything logged is durable there, so the log can
    // start over. If it did not, the records are kept so they remain available for a recovery.
    try {
        if (chronicleClosed) wal.discard();
        wal.close();
    } catch (Exception e) {
        if (firstException == null) firstException = e;
        else firstException.addSuppressed(e);
        log.error("Error closing the transaction WAL.", e);
    }

    // Always persist the sequence — even if engines failed to close cleanly
    long seq = systemTimeSequenceProvider.getLastSystemTimeSequence();
    Files.write(basePath.resolve(TXID_FILE_NAME), String.valueOf(seq).getBytes(StandardCharsets.UTF_8));
    log.info("Persisted systemTimeSequence={} to '{}'.", seq, basePath.resolve(TXID_FILE_NAME));

    if (firstException != null) throw firstException;
}

public static class SingleThreadedPersistingEventSink implements EventSink {

    /**
     * Volatile: may be swapped by {@link #setResultDelegate} while another thread produces results.
     */
    @Setter
    @Getter
    private volatile EventSink delegate;
    private final ChronicleEngine chronicleEngine;
    private final TransactionWal wal;
    private final SystemTimeSequenceProvider systemTimeSequenceProvider;
    private final String streamName;
    private final GeoMapper geoMapper;

    public SingleThreadedPersistingEventSink(
            ChronicleEngine chronicleEngine,
            TransactionWal wal,
            SystemTimeSequenceProvider systemTimeSequenceProvider,
            String streamName) {
        this.chronicleEngine = chronicleEngine;
        this.wal = wal;
        this.systemTimeSequenceProvider = systemTimeSequenceProvider;
        this.streamName = streamName;
        this.geoMapper = new GeoMapper(chronicleEngine.getSchema(streamName));
    }

    @Override
    public void receiveEvent(Event event) {
        long systemTime = systemTimeSequenceProvider.getNextSystemTimeSequence();

        long sysStart = event.getStartingSystemTime();
        long sysEnd = event.getEndingSystemTime();

        Object[] payload = new Object[event.getNumberOfAttributes() + 2];
        for (int i = 0; i < event.getNumberOfAttributes(); i++) {
            payload[i] = event.get(i);
        }
        payload[payload.length - 2] = sysStart;
        payload[payload.length - 1] = sysEnd;

        SimpleEvent persisted = new SimpleEvent(payload, event.getT1(), event.getT2());
        try {
            wal.log(streamName, persisted, systemTime);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write-ahead-log result event for '" + streamName + "'.", e);
        }
        chronicleEngine.pushEventWithSystemTime(streamName, persisted, systemTime);
        event.setSystemTime(systemTime);
        EventSink d = delegate; // single volatile read
        if (d != null) {
            d.receiveEvent(event);
        }
    }
}
}

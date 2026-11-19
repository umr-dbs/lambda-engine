package de.umr.lambda.rest.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.PreDestroy;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.range.Range;
import de.umr.chronicledb.event.store.snapshot.SystemTimeSequenceLong;
import de.umr.chronicledb.event.store.snapshot.SystemTimeSequenceProvider;
import de.umr.event.schema.SchemaException;
import de.umr.jepc.v2.api.util.Pair;
import de.umr.lambda.rest.RequestHandler;
import de.umr.lambda.rest.engine.query.QueryDescription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.lang.EPQueryCompiler;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.rest.engine.util.OutputSchemaComputer;

import static de.umr.chronicledb.event.store.tabPlus.base.AbstractTABPlusEventStore.systemTimeSequenceProvider;

public class ChronicleEngine implements SchemaProvider, AutoCloseable {

	private static final Logger				logger			= LoggerFactory.getLogger(ChronicleEngine.class);
	private final Path						basePath;
	private static final String				META_FILE_NAME		= "engine.mf";
	private static final String				QUERY_FILE_NAME 	= "queries.json";
	private static final String				CLUSTERED_FILE_NAME	= "clustered.json";
	private final IndexProvider				indexes				= new IndexProvider();
	private final Map<String, ClusteredStreamIndex>	clusteredIndexes		= new HashMap<>();
	private final Map<String, String>				streamToClusteredIndex	= new HashMap<>();
	private final Map<String, String>		queryRegistry;
	private static final ObjectMapper		objectMapper 	= new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

	private static final QueryCompiler		queryCompiler 	= new QueryCompiler();

	private final RequestHandler<QueryDescription, Cursor<Event>> requestHandler;

	private final AtomicLong 				counter			= new AtomicLong();


	public ChronicleEngine(Path basePath) throws IOException {
		logger.info("Starting ChronicleEngine");
		this.basePath = basePath;
		this.requestHandler = new SynchronousQueryHandler(this);
		final Path metaFile = basePath.resolve(META_FILE_NAME);
		final Path queryFile = basePath.resolve(QUERY_FILE_NAME);
		final Path clusteredFile = basePath.resolve(CLUSTERED_FILE_NAME);

		if ( !Files.exists(basePath) ) {
			logger.debug("Storage-Directory does not exist. Creating.");
			Files.createDirectories(basePath);
		}
		if ( Files.exists(metaFile) ) {
			List<String> streamNames = Files.readAllLines(metaFile);
			for (String name : streamNames) {
				Path path = basePath.resolve(name);
				indexes.put(StreamIndex.loadStreamIndex(path, name, systemTimeSequenceProvider));
			}
		}
		else {
			Files.createFile(metaFile);
		}
		if (Files.exists(clusteredFile)) {
			Map<String, List<String>> clusteredMeta = objectMapper.readValue(
					clusteredFile.toFile(), new TypeReference<HashMap<String, List<String>>>() {});
			for (Map.Entry<String, List<String>> entry : clusteredMeta.entrySet()) {
				String idxName = entry.getKey().toUpperCase();
				List<String> streamNames = entry.getValue();
				ClusteredStreamIndex idx = ClusteredStreamIndex.load(basePath, idxName, streamNames, systemTimeSequenceProvider);
				clusteredIndexes.put(idxName, idx);
				for (String sn : streamNames) {
					streamToClusteredIndex.put(sn.toUpperCase(), idxName);
				}
			}
		}
		if (Files.exists(queryFile)){
			queryRegistry = objectMapper.readValue(queryFile.toFile(), new TypeReference<HashMap<String, String>>() {});
		}
		else {
			queryRegistry = new HashMap<>();
		}
		logger.info("Started ChronicleEngine");
	}

	public List<String> getStreamNames() {
		Set<String> names = new TreeSet<>(indexes.indexes.keySet());
		names.addAll(streamToClusteredIndex.keySet());
		return new ArrayList<>(names);
	}
	
	public StreamInfo getStreamInfo(String name) throws IOException {
		String upper = name.toUpperCase();
		if (isClusteredStream(upper)) {
			ClusteredStreamIndex cidx = getClusteredIndexForStream(upper);
			return new StreamInfo(name, cidx.eventCount(upper), cidx.getKeyRange(upper).orElse(null), cidx.getSchema());
		}
		StreamIndex si = indexes.get(upper);
		return new StreamInfo(name, si.eventCount(), si.getKeyRange().orElse(null), si.getSchema());
	}

	public Cursor<Event> queryStreamInRange(String streamName, long sysTimeStart, long sysTimeEnd) throws IOException {
		String upper = streamName.toUpperCase();
		if (isClusteredStream(upper)) {
			return new ReverseCursor(getClusteredIndexForStream(upper).scan(upper, new Range<>(sysTimeStart, sysTimeEnd, true, true)));
		}
		return indexes.get(upper).scan(new Range<>(sysTimeStart, sysTimeEnd, true, true));
	}

	public synchronized void registerQuery(String query, String id) throws IOException {
		if (queryRegistry.containsKey(id)) throw new IllegalArgumentException("There is already a query registered for id \"" + id + "\"");

		// validity check
		try {
			computeSchema(query);
		} catch (SchemaException e) {
			throw new IllegalArgumentException("Invalid query: " + e.getMessage());
		}
		queryRegistry.put(id, query);
		objectMapper.writeValue(basePath.resolve(QUERY_FILE_NAME).toFile(), queryRegistry);
	}

	public synchronized void deleteRegisteredQuery(String id) throws IOException {
		if (!queryRegistry.containsKey(id)) throw new IllegalArgumentException("There is no query registered for id \"" + id + "\"");
		queryRegistry.remove(id);
		objectMapper.writeValue(basePath.resolve(QUERY_FILE_NAME).toFile(), queryRegistry);
	}

	public Map<String, String> getRegisteredQueries() {
		return queryRegistry;
	}

	public synchronized StreamIndex registerStream(String name, EventSchema schema) throws IOException {
		return registerStream(name, schema, Compression.LZ4);
	}

	public synchronized StreamIndex registerStream(String name, EventSchema schema, Compression compression) throws IOException {
		final String normalizedName = name.toUpperCase();
		final Path path = basePath.resolve(normalizedName);
		final StreamIndex index = StreamIndex.createStreamIndex(path, normalizedName, schema, systemTimeSequenceProvider, compression);
		indexes.put(index);
		Files.write(basePath.resolve(META_FILE_NAME), Collections.singletonList(normalizedName),
				StandardOpenOption.APPEND);
		return index;
	}

	/**
	 * Creates a new FrugalSkipList-backed clustered index that stores events for all given streams
	 * in a single on-disk structure. All streams must share the same {@code schema}.
	 */
	public synchronized void registerClusteredIndex(String indexName, List<String> streamNames, EventSchema schema) throws IOException {
		registerClusteredIndex(indexName, streamNames, schema, Compression.LZ4);
	}

	public synchronized void registerClusteredIndex(String indexName, List<String> streamNames, EventSchema schema, Compression compression) throws IOException {
		String normIndex = indexName.toUpperCase();
		if (clusteredIndexes.containsKey(normIndex))
			throw new IllegalArgumentException("Clustered index '" + normIndex + "' already exists.");
		for (String sn : streamNames) {
			String upper = sn.toUpperCase();
			if (streamExists(upper))
				throw new IllegalArgumentException("Stream '" + upper + "' is already registered.");
		}

		ClusteredStreamIndex idx = ClusteredStreamIndex.create(basePath, normIndex, streamNames, schema, systemTimeSequenceProvider, compression);
		clusteredIndexes.put(normIndex, idx);
		for (String sn : idx.getMemberStreams()) {
			streamToClusteredIndex.put(sn, normIndex);
		}
		persistClusteredMeta();
		logger.info("Registered clustered index '{}' for streams {} with compression={}.", normIndex, streamNames, compression);
	}

	public boolean clusteredIndexExists(String indexName) {
		return clusteredIndexes.containsKey(indexName.toUpperCase());
	}

	/**
	 * Registers an additional stream into an already-existing clustered index, sharing that index's
	 * on-disk structure and {@link EventSchema} with every other member.
	 */
	public synchronized void addStreamToClusteredIndex(String indexName, String streamName) throws IOException {
		String normIndex = indexName.toUpperCase();
		String normStream = streamName.toUpperCase();
		ClusteredStreamIndex idx = clusteredIndexes.get(normIndex);
		if (idx == null)
			throw new IllegalArgumentException("Clustered index '" + normIndex + "' does not exist.");
		if (streamExists(normStream))
			throw new IllegalArgumentException("Stream '" + normStream + "' is already registered.");

		idx.addStream(normStream);
		streamToClusteredIndex.put(normStream, normIndex);
		persistClusteredMeta();
		logger.info("Added stream '{}' to clustered index '{}'.", normStream, normIndex);
	}

	public void pushEvent(String stream, Event event) {
		String upper = stream.toUpperCase();
		if (isClusteredStream(upper)) {
			try {
				getClusteredIndexForStream(upper).pushEventWithSystemTime(upper, event, System.currentTimeMillis());
			} catch (IOException e) {
				throw new RuntimeException("Failed to push event to clustered stream '" + upper + "'", e);
			}
		} else {
			indexes.get(upper).pushEvent(event);
		}
	}

	public void pushEventWithSystemTime(String stream, Event event, long systemTime) {
		String upper = stream.toUpperCase();
		if (isClusteredStream(upper)) {
			try {
				getClusteredIndexForStream(upper).pushEventWithSystemTime(upper, event, systemTime);
			} catch (IOException e) {
				throw new RuntimeException("Failed to push event to clustered stream '" + upper + "'", e);
			}
		} else {
			indexes.get(upper).pushEventWithSystemTime(event, systemTime);
		}
	}

	public synchronized void removeStream(String name) throws IOException {
		final String normalizedName = name.toUpperCase();
		if (streamToClusteredIndex.containsKey(normalizedName))
			throw new UnsupportedOperationException(
					"Stream '" + normalizedName + "' belongs to a clustered index and cannot be removed individually.");

		indexes.remove(normalizedName).close();

		final Path metaPath = basePath.resolve(META_FILE_NAME);
		final Path metaTmpPath = basePath.resolve(META_FILE_NAME + ".tmp");
		final Path streamDir = basePath.resolve(normalizedName);

		Stream<String> strippedStream = Files.lines(metaPath).filter(x -> !x.equals(normalizedName));
		List<String> stripped = strippedStream.collect(Collectors.toList());
		strippedStream.close();
		Files.write(metaTmpPath, stripped, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
		Files.move(metaTmpPath, metaPath, StandardCopyOption.ATOMIC_MOVE);
		IOUtil.deleteDirectoryRecursively(streamDir);
	}

	@Override
	public EventSchema getSchema(String stream) {
		String upper = stream.toUpperCase();
		if (isClusteredStream(upper)) return getClusteredIndexForStream(upper).getSchema();
		return indexes.get(upper).getSchema();
	}

	public EPA translateQuery(String queryString) {
		LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(queryString, this);
		QueryCompiler compiler = new QueryCompiler();
		return compiler.compile(logicalOperator);
	}

	public EventSchema computeSchema(EPA epa) {
		return OutputSchemaComputer.computeRecursive(epa, indexes);
	}

	public EventSchema computeSchema(String queryString) {
		LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(queryString, this);
		EPA epa = queryCompiler.compile(logicalOperator);
		return OutputSchemaComputer.computeRecursive(epa, indexes);
	}

	public Pair<Cursor<? extends Event>, EventSchema> query(String queryString, long tstart, long tend) throws InterruptedException, ExecutionException {
		String queryLabel = "Query" + counter.getAndIncrement();
		LogicalOperator logicalOperator = EPQueryCompiler.compileQuery(queryString, this);
		EPA epa = queryCompiler.compile(logicalOperator);
		EventSchema eventSchema = OutputSchemaComputer.computeRecursive(epa, indexes);
		QueryDescription queryDescription = new QueryDescription(queryLabel, epa, new Range<>(tstart, tend, true, true));
		return new Pair<>(requestHandler.postRequest(queryDescription).get(), eventSchema);
	}

	public IndexProvider getIndexes() {
		return indexes;
	}

	@PreDestroy
	public void close() throws IOException {
		List<Throwable> errors = new ArrayList<>();
		try { indexes.closeAll(); } catch (Throwable t) { errors.add(t); }
		for (ClusteredStreamIndex cidx : clusteredIndexes.values()) {
			try { cidx.close(); } catch (Throwable t) { errors.add(t); }
		}
		if (!errors.isEmpty()) {
			IOException ex = new IOException("Error while shutting down ChronicleEngine.");
			errors.forEach(ex::addSuppressed);
			throw ex;
		}
	}

	public Pair<Cursor<? extends Event>,EventSchema> queryRegistered(String queryName, long tstart, long tend) throws ExecutionException, InterruptedException {
		return query(getRegisteredQuery(queryName), tstart, tend);
	}

	public String getRegisteredQuery(String queryId) {
		String query = queryRegistry.get(queryId);
		if (query == null) throw new IllegalArgumentException("There is no query registered for id \"" + queryId + "\"");
		return query;
	}

	public boolean streamExists(String streamName) {
		String upper = streamName.toUpperCase();
		return indexes.containsKey(upper) || streamToClusteredIndex.containsKey(upper);
	}

	private boolean isClusteredStream(String streamNameUpper) {
		return streamToClusteredIndex.containsKey(streamNameUpper);
	}

	/**
	 * The clustered index a stream belongs to, or empty if it is a plain stream of its own.
	 *
	 * Members of a clustered index do not appear in {@link #getIndexes()}, so anything listing
	 * streams has to go through {@link #getStreamNames()} and ask here which index each one
	 * sits in.
	 */
	public Optional<String> getClusteredIndexName(String streamName) {
		return Optional.ofNullable(streamToClusteredIndex.get(streamName.toUpperCase()));
	}

	private ClusteredStreamIndex getClusteredIndexForStream(String streamNameUpper) {
		String idxName = streamToClusteredIndex.get(streamNameUpper);
		if (idxName == null)
			throw new IllegalArgumentException("Stream '" + streamNameUpper + "' does not belong to any clustered index.");
		return clusteredIndexes.get(idxName);
	}

	private void persistClusteredMeta() throws IOException {
		Map<String, List<String>> meta = new LinkedHashMap<>();
		for (Map.Entry<String, ClusteredStreamIndex> entry : clusteredIndexes.entrySet()) {
			meta.put(entry.getKey(), new ArrayList<>(entry.getValue().getMemberStreams()));
		}
		objectMapper.writeValue(basePath.resolve(CLUSTERED_FILE_NAME).toFile(), meta);
	}

	public static class IndexProvider implements Iterable<StreamIndex> {

		private final Map<String, StreamIndex> indexes = new HashMap<>();

		public void put(StreamIndex idx) {
			if ( indexes.containsKey(idx.getStreamName().toUpperCase()) ) {
				throw new IllegalArgumentException("Stream \"" + idx.getStreamName() + "\" already exists.");
			}
			indexes.put(idx.getStreamName().toUpperCase(), idx);
		}

		public StreamIndex get(String name) {
			return Optional.ofNullable(indexes.get(name.toUpperCase()))
					.orElseThrow(() -> new IllegalArgumentException("Stream \"" + name + "\" does not exist.") );
		}

		public boolean containsKey(String name) {
			return indexes.containsKey(name.toUpperCase());
		}
		
		private StreamIndex remove(String name ) {
			return Optional.ofNullable(indexes.remove(name.toUpperCase()))
					.orElseThrow(() -> new IllegalArgumentException("Stream \"" + name + "\" does not exist.") );
		}

		public Set<Map.Entry<String, StreamIndex>> entrySet() {
			return indexes.entrySet();
		}

		@Override
		public Iterator<StreamIndex> iterator() {
			return indexes.values().iterator();
		}

		public void closeAll() throws IOException {
			List<Throwable> errors = new ArrayList<>();

			for (StreamIndex value : indexes.values()) {
				try {
					value.close();
				}
				catch (Throwable se) {
					errors.add(se);
				}
			}

			if ( !errors.isEmpty() ) {
				IOException t = new IOException("Error while shutting down ChronicleEngine.");
				errors.forEach(t::addSuppressed);
				throw t;
			}
		}
	}

	public static class ReverseCursor implements Cursor<Event>{

		private final LinkedList<Event> events = new LinkedList<>();
		private final Cursor<Event> in;
		private boolean open = false;

		public ReverseCursor(Cursor<Event> in){
			this.in = in;
		}

		@Override
		public Cursor<Event> open() throws IOException {
			in.open();
			while (in.hasNext()){
				events.addFirst(in.next());
			}
			open = true;
			in.close();
			return this;
		}

		@Override
		public boolean isOpen() {
			return open;
		}

		@Override
		public boolean isClosed() {
			return !open;
		}

		@Override
		public void close() throws IOException {
			events.clear();
			open = false;
		}

		@Override
		public boolean hasNext() {
			return !events.isEmpty();
		}

		@Override
		public Event next() {
			return events.removeFirst();
		}
	}
}

package de.umr.lambda.rest.engine;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.chronicledb.common.query.range.Range;
import de.umr.chronicledb.event.store.config.*;
import de.umr.chronicledb.event.store.event.SystemTimeWrapper;
import de.umr.chronicledb.event.store.skiplist.FrugalListEventStoreLoader;
import de.umr.chronicledb.event.store.skiplist.base.AbstractFrugalListEventStore;
import de.umr.chronicledb.event.store.skiplist.config.FrugalListEventStoreConfigPojo;
import de.umr.chronicledb.event.store.snapshot.SystemTimeSequenceProvider;
import de.umr.event.Event;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/**
 * Wraps a FrugalSkipList-backed {@link AbstractFrugalListEventStore} (a {@code ClusteredEventStore})
 * that stores events from multiple streams in a single on-disk structure.
 * <p>
 * All stream names are normalised to upper-case before being passed to the underlying store.
 */
public class ClusteredStreamIndex {

    private static final Logger log = LoggerFactory.getLogger(ClusteredStreamIndex.class);

    private final AbstractFrugalListEventStore store;
    private final String indexName;
    private final Set<String> memberStreams;

    private ClusteredStreamIndex(AbstractFrugalListEventStore store, String indexName, Set<String> memberStreams) {
        this.store = store;
        this.indexName = indexName;
        this.memberStreams = new LinkedHashSet<>(memberStreams);
    }

    /**
     * Creates a new clustered stream index on disk.
     *
     * @param basePath    directory under which the index directory will be created
     * @param indexName   name of the clustered index (becomes a sub-directory of basePath)
     * @param streamNames logical stream names that are part of this index (≥ 1)
     * @param schema      shared event schema for all member streams
     * @param provider    system-time sequence provider
     */
    public static ClusteredStreamIndex create(
            Path basePath, String indexName, List<String> streamNames,
            EventSchema schema, SystemTimeSequenceProvider provider) throws IOException {
        return create(basePath, indexName, streamNames, schema, provider, Compression.LZ4);
    }

    public static ClusteredStreamIndex create(
            Path basePath, String indexName, List<String> streamNames,
            EventSchema schema, SystemTimeSequenceProvider provider, Compression compression) throws IOException {
        if (streamNames == null || streamNames.isEmpty())
            throw new IllegalArgumentException("At least one stream name is required to create a clustered index.");

        String normIndex = indexName.toUpperCase();
        List<String> normStreams = normalized(streamNames);

        FrugalListEventStoreConfigPojo config = buildDefaultConfig(schema, compression);
        AbstractFrugalListEventStore store =
                FrugalListEventStoreLoader.create(basePath, normIndex, normStreams.get(0), config, provider);

        for (int i = 1; i < normStreams.size(); i++) {
            store.initialize(normStreams.get(i));
        }

        log.info("Created clustered index '{}' for streams {} with compression={}", normIndex, normStreams, compression);
        return new ClusteredStreamIndex(store, normIndex, new LinkedHashSet<>(normStreams));
    }

    /**
     * Loads an existing clustered stream index from disk.
     *
     * @param basePath    directory that contains the index directory
     * @param indexName   name of the clustered index directory
     * @param streamNames all member stream names (must match those used at creation)
     * @param provider    system-time sequence provider
     */
    public static ClusteredStreamIndex load(
            Path basePath, String indexName, List<String> streamNames,
            SystemTimeSequenceProvider provider) throws IOException {
        String normIndex = indexName.toUpperCase();
        List<String> normStreams = normalized(streamNames);

        AbstractFrugalListEventStore store =
                FrugalListEventStoreLoader.load(basePath, normIndex, normStreams.get(0), provider);

        for (int i = 1; i < normStreams.size(); i++) {
            store.initialize(normStreams.get(i));
        }

        log.info("Loaded clustered index '{}' for streams {}", normIndex, normStreams);
        return new ClusteredStreamIndex(store, normIndex, new LinkedHashSet<>(normStreams));
    }

    /**
     * Registers an additional stream into this already-created clustered index, sharing the same
     * on-disk structure and {@link EventSchema} as every other member. No-op if {@code streamName} is
     * already a member.
     */
    public void addStream(String streamName) {
        String normName = streamName.toUpperCase();
        if (memberStreams.contains(normName)) return;
        store.initialize(normName);
        memberStreams.add(normName);
    }

    public void pushEventWithSystemTime(String streamName, Event event, long systemTime) throws IOException {
        store.insert(streamName.toUpperCase(), new SystemTimeWrapper(event, systemTime));
    }

    public Cursor<Event> scan(String streamName, Range<Long> range) throws IOException {
        return store.scan(streamName.toUpperCase(), range);
    }

    public long eventCount(String streamName) throws IOException {
        long count = 0;
        Cursor<Event> c = store.scan(streamName.toUpperCase());
        c.open();
        while (c.hasNext()) {
            c.next();
            count++;
        }
        return count;
    }

    public Optional<Range<Long>> getKeyRange(String streamName) {
        return store.getKeyRangeForEventStream(streamName.toUpperCase());
    }

    public EventSchema getSchema() {
        return store.getSchema();
    }

    public boolean containsStream(String name) {
        return memberStreams.contains(name.toUpperCase());
    }

    public Set<String> getMemberStreams() {
        return Collections.unmodifiableSet(memberStreams);
    }

    public String getIndexName() {
        return indexName;
    }

    public void close() throws IOException {
        store.close();
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private static List<String> normalized(List<String> names) {
        List<String> result = new ArrayList<>(names.size());
        for (String n : names) result.add(n.toUpperCase());
        return result;
    }

    private static FrugalListEventStoreConfigPojo buildDefaultConfig(EventSchema schema, Compression compression) {
        List<AttributeConfigPojo> attribs = new ArrayList<>();
        for (Attribute a : schema) {
            attribs.add(new AttributeConfigPojo(a.getName(), a.getType(), a.isNullable()));
        }
        EventSchemaConfigPojo schemaPojo = new EventSchemaConfigPojo(attribs);
        BufferConfigPojo bufferPojo = new BufferConfigPojo();
        ContainerConfigPojo containerPojo = new ContainerConfigPojo(
                ContainerConfigPojo.ContainerType.MACRO_BLOCK, 8192, false, false,
                compression.chronicleType, false, 32768, 0.1f, 100, 50);
        BlockFactoryConfigPojo blockFactoryPojo = new BlockFactoryConfigPojo();

        FrugalListEventStoreConfigPojo config = new FrugalListEventStoreConfigPojo();
        config.setSchema(schemaPojo);
        config.setBufferConfig(bufferPojo);
        config.setContainerConfig(containerPojo);
        config.setBlockFactoryConfig(blockFactoryPojo);
        config.setNodeSpare(0.1f);
        config.setSecondaryIndexConfig(Collections.emptyList());
        config.setImplementation(FrugalListEventStoreConfigPojo.Implementation.SINGLE_THREADED);
        return config;
    }
}

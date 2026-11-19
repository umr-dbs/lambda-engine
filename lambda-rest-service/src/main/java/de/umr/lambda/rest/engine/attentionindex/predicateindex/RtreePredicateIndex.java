package de.umr.lambda.rest.engine.attentionindex.predicateindex;

import de.umr.chronicledb.common.util.KeyValue;
import de.umr.chronicledb.index.rtree.MainMemoryRTree;
import de.umr.chronicledb.index.rtree.ndgeometry.NDCoordinate;
import de.umr.chronicledb.index.rtree.ndgeometry.NDRectangle;
import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.rtree.RtreeConfig;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;

import java.io.IOException;
import java.util.*;

public class RtreePredicateIndex extends PredicateIndex<Geometry> {

    private final RtreeConfig config;
    private final int idx;
    private MainMemoryRTree<KeyValue<Geometry, Integer>> tree;
    private final Map<Integer, KeyValue<Geometry, Integer>> entries = new HashMap<>();

    public RtreePredicateIndex(EventSchema schema, String variable, RtreeConfig config) {
        super(schema, variable);
        this.config = config;
        this.idx = schema.getAttributeIndex(variables[0]);
    }

    @Override
    public Iterator<Integer> match(Event event) {
        if (tree == null) return Collections.emptyIterator();
        Geometry eventGeometry = (Geometry) event.get(idx);
        Envelope env = eventGeometry.getEnvelopeInternal();
        NDCoordinate min = new NDCoordinate(new double[]{env.getMinX(), env.getMinY()});
        NDCoordinate max = new NDCoordinate(new double[]{env.getMaxX(), env.getMaxY()});
        NDRectangle queryRect = new NDRectangle(min, max);
        try (var cursor = tree.get(queryRect).open()) {
            List<Integer> results = new ArrayList<>();
            while (cursor.hasNext()) {
                results.add(cursor.next().getValue());
            }
            return results.iterator();
        } catch (IOException e) {
            throw new RuntimeException("Failed to query RTree", e);
        }
    }

    @Override
    public void insert(Expression predicate, Geometry geometry) {
        if (tree == null) {
            try {
                tree = MainMemoryRTree.createTree(
                        config.getEntriesPerPage(),
                        2,
                        config.getKeyFunc(),
                        config.getSplit(),
                        config.getChooseSubtree(),
                        config.getOverflowTreatments());
            } catch (IOException e) {
                throw new RuntimeException("Failed to create RTree", e);
            }
        }
        KeyValue<Geometry, Integer> kv = new KeyValue<>(geometry, predicate.getId());
        try {
            tree.insert(kv);
        } catch (IOException e) {
            throw new RuntimeException("Failed to insert into RTree", e);
        }
        entries.put(predicate.getId(), kv);
    }

    @Override
    public void delete(int id) {
        KeyValue<Geometry, Integer> kv = entries.remove(id);
        if (kv == null || tree == null) return;
        Envelope env = kv.getKey().getEnvelopeInternal();
        NDCoordinate min = new NDCoordinate(env.getMinX(), env.getMinY());
        NDCoordinate max = new NDCoordinate(env.getMaxX(), env.getMaxY());
        NDRectangle rect = new NDRectangle(min, max);
        try {
            tree.removeAll(rect, entry -> entry.getValue().equals(id));
        } catch (Exception e) {
            throw new RuntimeException("Failed to delete from RTree", e);
        }
    }

    @Override
    public Set<Integer> getAll() {
        return Collections.unmodifiableSet(entries.keySet());
    }
}

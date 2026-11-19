package de.umr.lambda.rest.engine.attentionindex;

import de.umr.event.Event;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.atomic.LongConstant;
import de.umr.expressions.definition.atomic.SpatialConstant;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.logical.And;
import de.umr.expressions.definition.predicate.Less;
import de.umr.expressions.definition.predicate.LessEq;
import de.umr.expressions.definition.predicate.spatial.SpatialCovers;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;

import java.io.IOException;
import java.util.*;

public class PredicateIndexManagerTest {

    private static final GeometryFactory GF = new GeometryFactory();

    private EventSchema schemaWithLong;
    private EventSchema schemaWithGeometry;
    private EventSchema mixedSchema;

    @Before
    public void setUp() {
        schemaWithLong = new EventSchema(
                new Attribute("VALUE", Attribute.DataType.LONG)
        );
        schemaWithGeometry = new EventSchema(
                new Attribute("LOCATION", Attribute.DataType.GEOMETRY)
        );
        mixedSchema = new EventSchema(
                new Attribute("VALUE", Attribute.DataType.LONG),
                new Attribute("LOCATION", Attribute.DataType.GEOMETRY)
        );
    }

    // -------------------------------------------------------------------------
    // isIndexable
    // -------------------------------------------------------------------------

    @Test
    public void testIsIndexableWithValidRangeUsingLess() {
        And range = new And(
                new Less(new LongConstant(10L), new Variable("VALUE")),
                new Less(new Variable("VALUE"), new LongConstant(100L))
        );
        Assert.assertTrue(PredicateIndexManager.isIndexable(range));
    }

    @Test
    public void testIsIndexableWithValidRangeUsingLessEq() {
        And range = new And(
                new LessEq(new LongConstant(10L), new Variable("VALUE")),
                new LessEq(new Variable("VALUE"), new LongConstant(100L))
        );
        Assert.assertTrue(PredicateIndexManager.isIndexable(range));
    }

    @Test
    public void testIsIndexableWithMixedLessAndLessEq() {
        And range = new And(
                new Less(new LongConstant(10L), new Variable("VALUE")),
                new LessEq(new Variable("VALUE"), new LongConstant(100L))
        );
        Assert.assertTrue(PredicateIndexManager.isIndexable(range));
    }

    @Test
    public void testIsIndexableWithSingleLessIsNotIndexable() {
        Less single = new Less(new Variable("VALUE"), new LongConstant(100L));
        Assert.assertFalse(PredicateIndexManager.isIndexable(single));
    }

    @Test
    public void testIsIndexableWithSpatialCoversIsIndexable() {
        Geometry polygon = createPolygon(0, 0, 10, 10);
        SpatialCovers covers = new SpatialCovers(new SpatialConstant(polygon), new Variable("LOCATION"));
        Assert.assertTrue(PredicateIndexManager.isIndexable(covers));
    }

    @Test
    public void testIsIndexableWhenOperandOrderIsWrong() {
        // Constant must be on the LEFT of the first Less: c < VAR AND VAR < c
        // Here the order is flipped: VAR < c AND c < VAR — not a valid range
        And wrongOrder = new And(
                new Less(new Variable("VALUE"), new LongConstant(100L)),
                new Less(new LongConstant(10L), new Variable("VALUE"))
        );
        Assert.assertFalse(PredicateIndexManager.isIndexable(wrongOrder));
    }

    @Test
    public void testIsIndexableWithDifferentVariablesIsNotIndexable() {
        And differentVars = new And(
                new Less(new LongConstant(10L), new Variable("VALUE1")),
                new Less(new Variable("VALUE2"), new LongConstant(100L))
        );
        Assert.assertFalse(PredicateIndexManager.isIndexable(differentVars));
    }

    // -------------------------------------------------------------------------
    // getCoveredByExpression
    // -------------------------------------------------------------------------

    @Test
    public void testGetCoveredByExpressionWithValidSpatialCovers() {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        Geometry polygon = createPolygon(0, 0, 10, 10);
        SpatialCovers covers = new SpatialCovers(new SpatialConstant(polygon), new Variable("LOCATION"));

        var result = manager.getCoveredByExpression(covers);

        Assert.assertNotNull(result);
        Assert.assertEquals(polygon, result._1);
        Assert.assertEquals("LOCATION", result._2);
    }

    @Test
    public void testGetCoveredByExpressionWithFlippedOperandsReturnsNull() {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        Geometry polygon = createPolygon(0, 0, 10, 10);
        // Variable on left, SpatialConstant on right — not the expected form
        SpatialCovers covers = new SpatialCovers(new Variable("LOCATION"), new SpatialConstant(polygon));

        var result = manager.getCoveredByExpression(covers);

        Assert.assertNull(result);
    }

    @Test
    public void testGetCoveredByExpressionWithNonSpatialExpressionReturnsNull() {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        Less less = new Less(new LongConstant(10L), new Variable("VALUE"));

        var result = manager.getCoveredByExpression(less);

        Assert.assertNull(result);
    }

    @Test
    public void testGetCoveredByExpressionExtractsDifferentPolygons() {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        Geometry polygon1 = createPolygon(0, 0, 5, 5);
        Geometry polygon2 = createPolygon(10, 10, 20, 20);

        var result1 = manager.getCoveredByExpression(
                new SpatialCovers(new SpatialConstant(polygon1), new Variable("LOCATION")));
        var result2 = manager.getCoveredByExpression(
                new SpatialCovers(new SpatialConstant(polygon2), new Variable("LOCATION")));

        Assert.assertEquals(polygon1, result1._1);
        Assert.assertEquals(polygon2, result2._1);
    }

    // -------------------------------------------------------------------------
    // insert — count, predicates, getAll
    // -------------------------------------------------------------------------

    @Test
    public void testInsertRangeIncreasesCountAndTracksId() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        And range = rangeExpression("VALUE", 10L, 100L);

        manager.insert(range);

        Assert.assertEquals(1, manager.getCount());
        Assert.assertTrue(manager.getPredicates().contains(range.getId()));
        Assert.assertTrue(manager.getAll().contains(range.getId()));
    }

    @Test
    public void testInsertSpatialCoversIncreasesCountAndTracksId() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        SpatialCovers covers = spatialCoversExpression(0, 0, 10, 10, "LOCATION");

        manager.insert(covers);

        Assert.assertEquals(1, manager.getCount());
        Assert.assertTrue(manager.getPredicates().contains(covers.getId()));
        Assert.assertTrue(manager.getAll().contains(covers.getId()));
    }

    @Test
    public void testInsertBothRangeAndSpatialTracksAll() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(mixedSchema);
        And range = rangeExpression("VALUE", 10L, 100L);
        SpatialCovers covers = spatialCoversExpression(0, 0, 10, 10, "LOCATION");

        manager.insert(range);
        manager.insert(covers);

        Assert.assertEquals(2, manager.getCount());
        Set<Integer> all = manager.getAll();
        Assert.assertTrue(all.contains(range.getId()));
        Assert.assertTrue(all.contains(covers.getId()));
    }

    // -------------------------------------------------------------------------
    // match — range
    // -------------------------------------------------------------------------

    @Test
    public void testMatchRangeReturnsPredicateForValueInRange() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        And range = rangeExpression("VALUE", 10L, 100L);
        manager.insert(range);

        Event event = new SimpleEvent(new Object[]{50L}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertTrue(matched.contains(range.getId()));
    }

    @Test
    public void testMatchRangeReturnsNothingForValueAboveUpperBound() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        And range = rangeExpression("VALUE", 10L, 100L);
        manager.insert(range);

        Event event = new SimpleEvent(new Object[]{200L}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertFalse(matched.contains(range.getId()));
    }

    @Test
    public void testMatchRangeReturnsNothingForValueBelowLowerBound() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        And range = rangeExpression("VALUE", 10L, 100L);
        manager.insert(range);

        Event event = new SimpleEvent(new Object[]{0L}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertFalse(matched.contains(range.getId()));
    }

    @Test
    public void testMatchReturnsBothRangesWhenValueFallsInBoth() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        And wide  = rangeExpression("VALUE", 10L,  100L);
        And narrow = rangeExpression("VALUE", 40L,  60L);
        manager.insert(wide);
        manager.insert(narrow);

        // 50 is in both [10,100] and [40,60]
        Event event = new SimpleEvent(new Object[]{50L}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertTrue(matched.contains(wide.getId()));
        Assert.assertTrue(matched.contains(narrow.getId()));
    }

    @Test
    public void testMatchReturnsOnlyWideRangeWhenValueIsInWideButNotNarrow() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        And wide   = rangeExpression("VALUE", 10L, 100L);
        And narrow = rangeExpression("VALUE", 40L,  60L);
        manager.insert(wide);
        manager.insert(narrow);

        // 20 is in [10,100] but NOT in [40,60]
        Event event = new SimpleEvent(new Object[]{20L}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertTrue(matched.contains(wide.getId()));
        Assert.assertFalse(matched.contains(narrow.getId()));
    }

    // -------------------------------------------------------------------------
    // match — spatial
    // -------------------------------------------------------------------------

    @Test
    public void testMatchSpatialReturnsPredicateForPointInsidePolygon() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        SpatialCovers covers = spatialCoversExpression(0, 0, 10, 10, "LOCATION");
        manager.insert(covers);

        Event event = new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5))}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertTrue(matched.contains(covers.getId()));
    }

    @Test
    public void testMatchSpatialReturnsNothingForPointOutsidePolygon() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        SpatialCovers covers = spatialCoversExpression(0, 0, 10, 10, "LOCATION");
        manager.insert(covers);

        Event event = new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(50, 50))}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertFalse(matched.contains(covers.getId()));
    }

    @Test
    public void testMatchSpatialReturnsBothPredicatesForOverlappingPolygons() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        SpatialCovers covers1 = spatialCoversExpression(0,  0, 20, 20, "LOCATION");
        SpatialCovers covers2 = spatialCoversExpression(5,  5, 15, 15, "LOCATION");
        manager.insert(covers1);
        manager.insert(covers2);

        // Point at (10,10) lies in both polygons' bounding boxes
        Event event = new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(10, 10))}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertTrue(matched.contains(covers1.getId()));
        Assert.assertTrue(matched.contains(covers2.getId()));
    }

    @Test
    public void testMatchSpatialNoPredicatesBeforeInsert() {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);

        Event event = new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5))}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertTrue(matched.isEmpty());
    }

    // -------------------------------------------------------------------------
    // delete
    // -------------------------------------------------------------------------

    @Test
    public void testDeleteSpatialPredicateDecreasesCountAndRemovesFromAll() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        SpatialCovers covers = spatialCoversExpression(0, 0, 10, 10, "LOCATION");
        manager.insert(covers);

        manager.delete(covers.getId());

        Assert.assertEquals(0, manager.getCount());
        Assert.assertFalse(manager.getAll().contains(covers.getId()));
        Assert.assertFalse(manager.getPredicates().contains(covers.getId()));
    }

    @Test
    public void testDeleteSpatialPredicateNoLongerMatchesEvents() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        SpatialCovers covers = spatialCoversExpression(0, 0, 10, 10, "LOCATION");
        manager.insert(covers);
        manager.delete(covers.getId());

        Event event = new SimpleEvent(new Object[]{GF.createPoint(new Coordinate(5, 5))}, 1L, 2L);
        List<Integer> matched = toList(manager.match(event));

        Assert.assertFalse(matched.contains(covers.getId()));
    }

    @Test
    public void testDeleteOnlyTargetedPredicateKeepsOtherIntact() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithGeometry);
        SpatialCovers covers1 = spatialCoversExpression(0,  0, 10, 10, "LOCATION");
        SpatialCovers covers2 = spatialCoversExpression(5,  5, 15, 15, "LOCATION");
        manager.insert(covers1);
        manager.insert(covers2);

        manager.delete(covers1.getId());

        Assert.assertEquals(1, manager.getCount());
        Assert.assertFalse(manager.getAll().contains(covers1.getId()));
        Assert.assertTrue(manager.getAll().contains(covers2.getId()));
    }

    @Test
    public void testDeleteRangePredicateDecreasesCountAndRemovesFromPredicates() throws IOException {
        PredicateIndexManager manager = new PredicateIndexManager(schemaWithLong);
        And range = rangeExpression("VALUE", 10L, 100L);
        manager.insert(range);

        manager.delete(range.getId());

        Assert.assertEquals(0, manager.getCount());
        Assert.assertFalse(manager.getPredicates().contains(range.getId()));
    }

    // -------------------------------------------------------------------------
    // helpers
    // -------------------------------------------------------------------------

    private And rangeExpression(String variable, long lower, long upper) {
        return new And(
                new Less(new LongConstant(lower), new Variable(variable)),
                new Less(new Variable(variable), new LongConstant(upper))
        );
    }

    private SpatialCovers spatialCoversExpression(double minX, double minY, double maxX, double maxY,
                                                   String variable) {
        Geometry polygon = createPolygon(minX, minY, maxX, maxY);
        return new SpatialCovers(new SpatialConstant(polygon), new Variable(variable));
    }

    private Geometry createPolygon(double minX, double minY, double maxX, double maxY) {
        return GF.createPolygon(new Coordinate[]{
                new Coordinate(minX, minY),
                new Coordinate(maxX, minY),
                new Coordinate(maxX, maxY),
                new Coordinate(minX, maxY),
                new Coordinate(minX, minY)
        });
    }

    private <T> List<T> toList(Iterator<T> iter) {
        List<T> list = new ArrayList<>();
        iter.forEachRemaining(list::add);
        return list;
    }
}

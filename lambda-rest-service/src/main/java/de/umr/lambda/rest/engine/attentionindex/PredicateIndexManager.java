package de.umr.lambda.rest.engine.attentionindex;

import de.umr.event.Event;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.atomic.Constant;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.atomic.SpatialConstant;
import de.umr.expressions.definition.logical.And;
import de.umr.expressions.definition.predicate.Less;
import de.umr.expressions.definition.predicate.LessEq;
import de.umr.expressions.definition.predicate.spatial.SpatialCovers;
import org.locationtech.jts.geom.Geometry;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.HINTmPredicateIndex;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.RtreePredicateIndex;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.ScanLine;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.HINTmConfig;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm.LongRange;
import de.umr.lambda.rest.engine.attentionindex.predicateindex.rtree.RtreeConfig;
import de.umr.lambda.rest.engine.attentionindex.utils.CombinedIterator;
import de.umr.jepc.v2.api.util.Pair;

import java.io.IOException;
import java.util.*;

/**
 * Keeps track of active predicate indexes and which indexes to use for which predicates.
 * Also acts as a interface to all predicate indexes for the ATree so that individual indexes don't have to be accessed.
 * Stud implementation with only scanline index.
 */
public class PredicateIndexManager {
    private final ScanLine scanLine;
    private final EventSchema schema;
    private final Map<String, HINTmPredicateIndex> hintm;
    private final Map<String, RtreePredicateIndex> rTree;
    private final Collection<Integer> predicates;
    private int count = 0;

    public PredicateIndexManager(EventSchema schema) {
        scanLine = new ScanLine(schema);
        hintm = new HashMap<>();
        rTree = new HashMap<>();
        predicates = new LinkedList<>();
        this.schema = schema;
        for (int i = 0; i < schema.getNumAttributes(); i++) {
            if (Attribute.DataType.LONG == schema.getAttribute(i).getType()) {
                String name = schema.getAttribute(i).getName().toUpperCase();
                Attribute.DataType dataType = schema.getAttribute(i).getType();
                int m = dataType == Attribute.DataType.INTEGER ? 11 : 16;
                long lowerBound = dataType == Attribute.DataType.INTEGER ? (long) (-1*Math.pow(2,10)) : (long) (-1*Math.pow(2,15));
                long upperBound = dataType == Attribute.DataType.INTEGER ? (long) (Math.pow(2,10)) : (long) (Math.pow(2,15));
                hintm.put(name, new HINTmPredicateIndex(schema, name, new HINTmConfig(m, lowerBound, upperBound, 1)));
            }
        }
    }

    public Iterator<Integer> match(Event event) {
        Stack<Iterator<Integer>> result = new Stack<>();
        for (var tree : hintm.values()) {
            result.push(tree.match(event));
        }
        for (var tree : rTree.values()) {
            result.push(tree.match(event));
        }
        result.push(scanLine.match(event));
        return new CombinedIterator<>(result);
    }

    public void insert(Expression predicate) {
        Pair<Pair<Long, Long>, String> rangeInfo;
        Pair<Geometry, String> geometryInfo;
        if ((rangeInfo = getRangeExpression(predicate)) != null) {
            var range = rangeInfo._1;
            var variable = rangeInfo._2;
            if (hintm.containsKey(variable.toUpperCase())) {
                hintm.get(variable.toUpperCase()).insert(predicate, new LongRange(range._1, range._2));
            } else {
                scanLine.insert(predicate, null);
            }
        } else if ((geometryInfo = getCoveredByExpression(predicate)) != null) {
            String name = geometryInfo._2;
            Geometry geometry = geometryInfo._1;
            rTree.computeIfAbsent(name, n -> new RtreePredicateIndex(schema, n, new RtreeConfig()))
                    .insert(predicate, geometry);
        } else {
            scanLine.insert(predicate, null);
        }
        predicates.add(predicate.getId());
        count++;
    }

    public void addIndexHint(String variable, long lowerBound, long upperBound, int m) {
        var config = new HINTmConfig(m, lowerBound, upperBound, 1);
        var tree = new HINTmPredicateIndex(schema, variable, config);
        hintm.put(variable, tree);
    }

    public static boolean isIndexable(Expression expression) {
        return getRangeExpression(expression) != null || getCoveredByExpression(expression) != null;
    }

    private static Pair<Pair<Long, Long>, String> getRangeExpression(Expression expr) {
        if (expr instanceof And && expr.getArity() == 2) {
            Expression first = expr.getInput(0);
            Expression second = expr.getInput(1);
            if ((first instanceof Less || first instanceof LessEq) && (second instanceof Less || second instanceof LessEq)) {
                Expression firstLeft = first.getInput(0);
                Expression firstRight = first.getInput(1);
                Expression secondLeft = second.getInput(0);
                Expression secondRight = second.getInput(1);
                if (firstLeft instanceof Constant && firstRight instanceof Variable
                        && secondLeft instanceof Variable && secondRight instanceof Constant) {
                    String firstVar = ((Variable) firstRight).getName();
                    String secondVar = ((Variable) secondLeft).getName();
                    Object val1 = ((Constant<?>) firstLeft).getValue();
                    Object val2 = ((Constant<?>) secondRight).getValue();
                    Long firstConstant = toLong(val1);
                    Long secondConstant = toLong(val2);
                    if (firstConstant == null || secondConstant == null) return null;
                    if (Objects.equals(firstVar, secondVar)) {
                        return new Pair<>(new Pair<>(firstConstant, secondConstant), firstVar);
                    }
                }
            }
        }
        return null;
    }

    private static Long toLong(Object val) {
        if (val instanceof Long)    return (Long) val;
        if (val instanceof Integer) return ((Integer) val).longValue();
        if (val instanceof Short)   return ((Short) val).longValue();
        if (val instanceof Byte)    return ((Byte) val).longValue();
        return null;
    }

    public static Pair<Geometry, String> getCoveredByExpression(Expression expression) {
        if (expression instanceof SpatialCovers) {
            Expression left = expression.getInput(0);
            Expression right = expression.getInput(1);
            if (left instanceof SpatialConstant && right instanceof Variable) {
                Geometry geometry = ((SpatialConstant) left).getValue();
                String variableName = ((Variable) right).getName();
                return new Pair<>(geometry, variableName);
            }
        }
        return null;
    }

    public void delete(int id) {
        scanLine.delete(id);
        for (var tree : rTree.values()) {
            tree.delete(id);
        }
        predicates.remove((Integer) id);
        count--;
    }

    public Set<Integer> getAll() {
        Set<Integer> all = new HashSet<>(scanLine.getAll());
        for (var tree : hintm.values()) {
            all.addAll(tree.getAll());
        }
        for (var tree : rTree.values()) {
            all.addAll(tree.getAll());
        }
        return all;
    }

    public int getCount() {
        return count;
    }

    public Collection<Integer> getPredicates() {
        return predicates;
    }
}

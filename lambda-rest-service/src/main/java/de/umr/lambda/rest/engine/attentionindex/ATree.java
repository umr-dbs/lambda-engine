package de.umr.lambda.rest.engine.attentionindex;

import de.umr.event.Event;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.lambda.rest.engine.attentionindex.node.INode;
import de.umr.lambda.rest.engine.attentionindex.node.LNode;
import de.umr.lambda.rest.engine.attentionindex.node.Node;
import de.umr.lambda.rest.engine.attentionindex.utils.CombinedIterator;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

public class ATree {
    private final Logger log = LogManager.getLogger();
    private final ATreeConfig config;
    private final Map<Integer, Node> nodes = new HashMap<>();
    private final PredicateIndexManager indexManager;
    private int maxLevel = 0;

    public ATree(EventSchema schema) {
        indexManager = new PredicateIndexManager(schema);
        this.config = ATreeConfig.NO_FEATURES;
    }

    public ATree(EventSchema schema, ATreeConfig config) {
        indexManager = new PredicateIndexManager(schema);
        this.config = config;
    }

    public Node insert(Expression expression, String tag)  {
        var node = insert(expression);
        if (node != null)
            node.addTag(tag);
        return node;
    }

    public Node insert(Expression expression)  {
        // keep track of inserted expressions by their ID as they won't be distinguishable with subexpressions after insertion
        var expr = expression;
        if (config.isZeroSuppressionFilter()) {
            expr = LogicalConversion.pushNotDown(expr);
            expr = LogicalConversion.flipPredicates(expr);
            expr = LogicalConversion.removeByIdempotence(expr);
        }
        if (!expr.isPredicate() && expr.getChildExpressions().size() == 0)
            return null;
        return insertInternal(expr);
    }

    private Node insertInternal(Expression expression) {
        var id = expression.getId();
        if (nodes.containsKey(id)) {
            return nodes.get(id);
        } else {
            if (expression.isPredicate() || PredicateIndexManager.isIndexable(expression)) {
                var node = new LNode(expression);
                nodes.put(id, node);
                indexManager.insert(expression);
                if (config.isLogging()) {
                    log.info("Generate LNODE {} for {}", id, expression);
                }
                return node;
            } else {
                if (config.isReorganize()) {
                    reorganize(expression);
                }
                id = expression.getId();
                var childNodes = new LinkedList<Node>();
                for (var childExpression : expression.getChildExpressions()) {
                    var childNode = insertInternal(childExpression);
                    childNodes.add(childNode);
                }
                var node = new INode(childNodes, expression, config.isPropagationOnDemand());
                if (node.getLevel() >= maxLevel)
                    maxLevel = node.getLevel();
                for (var childNode : childNodes) {
                    childNode.addParent(node);
                }
                nodes.put(id, node);
                if (config.isLogging()) {
                    var childIds = childNodes.stream().map(Node::getId).collect(Collectors.toList());
                    log.info("Generate INODE {} at {} for {}, children: {}", id, node.getLevel(), expression, (childIds));
                }
                if (config.isSelfAdjust()) {
                    selfAdjust(node);
                }
                if (config.isPropagationOnDemand()) {
                    node.updatePoD();
                }
                return node;
            }
        }
    }

    /**
     * Checks if parentNode can use newNode as a child and changes state accordingly if possible
     * @param parentNode The candidate parent node of newNode
     * @param newNode The candidate child node of parentNode
     */
    private void update(INode parentNode, INode newNode) {
        if ( parentNode.getId() != newNode.getId() &&
                parentNode.getOperator() == newNode.getOperator() &&
                new HashSet<>(parentNode.getChildren()).containsAll(newNode.getChildren()) &&
                parentNode.getChildren().size() > newNode.getChildren().size()) {

            var oldId = parentNode.getId();

            // create the new list of all child expressions: newNode + everything that isn't covered by newNode
            List<Node> newChildExpressionsOfParent = new LinkedList<>();
            newChildExpressionsOfParent.add(newNode);
            for (var childNode : parentNode.getChildren()) {
                // add old child expression to new parent IF not covered by newNode already
                if (!newNode.getChildren().contains(childNode)) {
                    newChildExpressionsOfParent.add(childNode);
                }
            }

            // update the parent node with the new expression and update child connections accordingly
            var newExpression = parentNode.getOperator().newOfKind(
                    newChildExpressionsOfParent.stream().map(Node::getExpression).toArray(Expression[]::new));
            parentNode.setExpression(newExpression);
            var toBeRemoved = new LinkedList<>(parentNode.getChildren());
            toBeRemoved.removeIf(newChildExpressionsOfParent::contains);
            for (var node : toBeRemoved) {
                parentNode.removeChild(node);
                node.removeParent(parentNode);
                deleteInternal(node);
            }
            parentNode.addChild(newNode);
            newNode.addParent(parentNode);

            // update the parentNode id in the nodes map
            assert !nodes.containsKey(parentNode.getId());
            assert nodes.containsKey(oldId);
            nodes.put(parentNode.getId(), parentNode);
            nodes.remove(oldId);

            // update levels
            var level = parentNode.updateLevels();
            maxLevel = Math.max(maxLevel, level);
        }
    }

    public void selfAdjust(INode newNode) {
        var parents = newNode.getChildren()
                .stream()
                .map(Node::getParents)
                .flatMap(Collection::stream)
                .collect(Collectors.toList());
        for (var parentNode : parents) {
            update(parentNode, newNode);
        }
    }

    private Collection<Expression> maximizeExpressionOverlap(Collection<Expression> U, Operator operator) {
        Collection<Integer> ids = U
                .stream()
                .map(Expression::getId)
                .collect(Collectors.toList());
        // all nodes that have the same operator as the parameter and whose children are a subset of U
        var candidates = nodes.values()
                .stream()
                .filter(node -> node instanceof INode)
                .map(node -> (INode) node)
                .filter(x -> x.getOperator() == operator)
                .filter(x -> x.getChildren().size() > 1) // Or(p) is no improvement over p directly
                .filter(x -> ids.containsAll(x.getChildren().stream().map(Node::getId).collect(Collectors.toList())))
                .sorted(Comparator.comparingInt(x -> x.getChildren().size())) // Sort for greedy
                .collect(Collectors.toList());
        // expressions already covered by the result set (represented through their id), alreadyCovered is a subset of U
        var alreadyCovered = new HashSet<Expression>();
        var result = new HashSet<Expression>();
        // greedy
        for (var candidate : candidates) {
            if (candidate.getExpression().getChildExpressions().stream().noneMatch(alreadyCovered::contains)) {
                result.add(candidate.getExpression());
                assert nodes.get(candidate.getExpression().getId()) != null;
                alreadyCovered.addAll(candidate.getExpression().getChildExpressions());
            }
        }
        return result;
    }

    public void reorganize(Expression expression) {
        if (expression.isPredicate())
            return;
        Collection<Expression> U = expression.getChildExpressions();
        List<Expression> C = new LinkedList<>();
        while (!U.isEmpty()) {
            var S = maximizeExpressionOverlap(U, Operator.of(expression));
            if (S.isEmpty())
                break;
            U.removeIf(x -> S.stream()
                    .map(Expression::getChildExpressions)
                    .flatMap(List::stream)
                    .anyMatch(y -> x.getId() == y.getId()));
            C.addAll(S);
        }
        C.addAll(U);
        expression.setChildExpressions(C);
    }

    /**
     * Matches the index structure against the given event
     * @param event The event with which to match the index structure
     * @return The set of all tags that correspond to expressions that match the event
     */
    public Set<String> match(Event event) {
        var iter = matchFast(event);
        var result = new HashSet<String>();
        while (iter.hasNext())
            result.add(iter.next());
        return result;
    }

    public Iterator<String> matchFast(Event event) {
        List<HashSet<Node>> Q = new ArrayList<>(maxLevel + 2);
        LinkedList<Node> toBeCleaned = new LinkedList<>();
        var firstLevel = new HashSet<Node>(indexManager.getCount());
        var predicates = indexManager.match(event);
        while (predicates.hasNext()) {
            var predicate = predicates.next();
            LNode lNode = (LNode) nodes.get(predicate);
            lNode.setResult(EvaluationResult.TRUE);
            firstLevel.add(lNode);
        }
        // if zero suppression filter is turned off, false predicates have to be set and propagated too
        if (!config.isZeroSuppressionFilter()) {
            // add predicates to false
            for (int id : indexManager.getPredicates()) {
                var predicate = (LNode) nodes.get(id);
                if (!firstLevel.contains(predicate)) {
                    predicate.setResult(EvaluationResult.FALSE);
                    firstLevel.add(predicate);
                }
            }
        }
        Q.add(firstLevel);
        for (int level = 0; level <= maxLevel; level++) {
            Q.add(new HashSet<>());
        }
        var result = new Stack<Iterator<String>>();
        var count = new ArrayList<Integer>();
        for (int i = 0; i <= maxLevel; i++) {
            count.add(0);
        }
        for (int level = 0; level <= maxLevel; level++) {
            for (Node node : Q.get(level)) {
                count.set(level, count.get(level) + 1);
                var id = node.getId();
                var evaluationResult = node.evaluate();
                toBeCleaned.add(node);
                if (config.isZeroSuppressionFilter() && evaluationResult != EvaluationResult.TRUE) { // zero suppression
                    continue;
                }
                for (var parentNode : node.getParents()) {
                    parentNode.addOperandResult(id, evaluationResult);
                    var plevel = parentNode.getLevel();
                    Q.get(plevel).add(parentNode);
                    if (plevel == level){
                        throw new RuntimeException("Parent node with same level " + level + " as child node! " + parentNode.getExpression() + " -> " + node.getExpression());
                    }
                }
                if (evaluationResult == EvaluationResult.TRUE) {
                    result.push(node.getTags().iterator());
                }
            }
        }
        for (var node : toBeCleaned) {
            node.clean();
        }
        return new CombinedIterator<>(result);
    }

    /**
     * Deletes the node tag and performs deletion operations on the index if needed
     * @param tag The tag which has to be deleted
     */
    public void delete(String tag) {
        List<Node> tagged = nodes.values().stream()
                .filter(x -> x.getTags().contains(tag))
                .collect(Collectors.toList());
        for (var node : tagged) {
            node.removeTag(tag);
            deleteInternal(node);
        }
    }

    private void deleteInternal(Node node) {
        if (node.getTags().size() == 0 && node.getUseCount() == 0) {
            // if the expression is a predicate, we have to remove it from predicate indexes
            indexManager.delete(node.getId());
            // node gets removed from set of all nodes
            nodes.remove(node.getId());
            // all child nodes have to be updated, their use count decremented and checked for deletion
            if (node instanceof INode) {
                var inode = (INode) node;
                for (var child : inode.getChildren()) {
                    child.removeParent(node);
                    deleteInternal(child);
                }
            }
        }
    }

    ///
    /// Exposed methods for adding predicate indexes
    ///

    public void addHintIndex(String variable, long lowerBound, long upperBound, int m) {
        indexManager.addIndexHint(variable, lowerBound, upperBound, m);
    }

    ///
    /// Following methods are meant for checking the state in functionality tests
    ///

    public long lNodeCount() {
        return nodes.entrySet()
                .stream()
                .filter(x -> x.getValue() instanceof LNode)
                .count();
    }

    public long iNodeCount() {
        return nodes.entrySet()
                .stream()
                .filter(x -> x.getValue() instanceof INode)
                .count();
    }

    private Collection<Node> getPredicateNodes() {
        return nodes.values().stream()
                .filter(x -> x instanceof LNode)
                .collect(Collectors.toList());
    }

    // This should always return 0 as a node that isn't tagged and doesn't have nay parents, shouldn't exit
    public long countParentlessUntaggedINodes() {
        long count = 0;
        var all = new Stack<Node>();
        for (var predicate : getPredicateNodes())
            all.push(predicate);
        while (!all.isEmpty()) {
            var node = all.pop();
            if (node.getParents().size() == 0 && node.getTags().size() == 0) {
                count++;
            }
            for (var parent : node.getParents())
                all.push(parent);
        }
        return count;
    }

    public long countConnections() {
        long count = 0;
        var visited = new HashSet<>();
        var all = new Stack<Node>();
        for (var predicate : getPredicateNodes())
            all.push(predicate);
        while (!all.isEmpty()) {
            var node = all.pop();
            if (!visited.contains(node)) {
                visited.add(node);
                for (var parent : node.getParents()) {
                    count++;
                    all.push(parent);
                }
            }
        }
        return count;
    }

    public long reachableNodeCount() {
        long count = 0;
        var visited = new HashSet<>();
        var all = new Stack<Node>();
        for (var predicate : getPredicateNodes())
            all.push(predicate);
        while (!all.isEmpty()) {
            var node = all.pop();
            if (!visited.contains(node)) {
                count++;
                visited.add(node);
                assert node.getParents().size() != 0 || node.getTags().size() > 0; // Either has parent or is a tagged
                for (var parent : node.getParents())
                    all.push(parent);
            }
        }
        return count;
    }

    public boolean doesNodeExist(int id) {
        return nodes.containsKey(id);
    }

    public boolean isParentOf(int child, int parent) {
        return nodes.get(child).getParents().stream().anyMatch(x -> x.getId() == parent);
    }

    public int childCount(int id) {
        return ((INode) nodes.get(id)).getChildren().size();
    }
}

package de.umr.lambda.rest.engine.attentionindex.node;

import de.umr.expressions.definition.Expression;
import de.umr.lambda.rest.engine.attentionindex.EvaluationResult;

import java.util.*;

/**
 * The expression of a node is immutable.
 */
public abstract class Node {
    protected Expression expression;
    private int id; // cached expression id
    private final Set<INode> parents;
    private final List<String> tags;

    public Node(Expression expression) {
        this.expression = expression;
        this.parents = new HashSet<>();
        this.tags = new LinkedList<>();
        this.id = expression.getId();
    }

    public void addTag(String tag) {
        this.tags.add(tag);
    }

    public void removeTag(String tag) {
        this.tags.remove(tag);
    }

    public Collection<String> getTags() {
        return tags;
    }

    public int getUseCount() {
        return getParents().size();
    }

    abstract public EvaluationResult evaluate();

    abstract public void clean();

    abstract public int getLevel();

    public Expression getExpression() {
        return expression;
    }

    public void addParent(INode node) {
        parents.add(node);
    }

    public boolean removeParent(Node node) {
        return parents.removeIf(x -> x == node);
    }

    public Set<INode> getParents() {
        return parents;
    }

    public int getId() {
        return id;
    }

    public void setExpression(Expression expression) {
        this.expression = expression;
        this.id = expression.getId();
    }
}

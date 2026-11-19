package de.umr.lambda.rest.engine.attentionindex.node;

import de.umr.expressions.definition.Expression;
import de.umr.lambda.rest.engine.attentionindex.EvaluationResult;
import de.umr.lambda.rest.engine.attentionindex.Operator;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class INode extends Node {

    // not viable to be moddeled as final -> recreation of a whole path on one change
    private final Set<Node> children;
    private final Operator operator;
    private final boolean poD;
    private Node keep;
    private int operandsCount;
    int level;
    private int receivedCount;
    private boolean operandsContainsTrue;
    private boolean operandsContainsFalse;
    private boolean operandsContainsUndefined;

    public INode(List<Node> children, Expression expression, boolean poD) {
        super(expression);
        this.level = children.stream().mapToInt(Node::getLevel).max().orElse(0) + 1;
        this.operandsCount = children.size();
        this.children = new HashSet<>(children);
        this.operator = Operator.of(expression);
        this.poD = poD;
        this.clean();
    }

    @Override
    public EvaluationResult evaluate() {
        if (poD && operator == Operator.AND) {
            if (receivedCount == 0)
                return EvaluationResult.FALSE;
            if (receivedCount < operandsCount) {
                for (var child : children) {
                    if (child != keep) {
                        addOperandResult(child.getId(), child.evaluate());
                    }
                }
            }
        }
        switch (operator) {
            case AND:
                if (operandsCount == receivedCount && !operandsContainsUndefined && !operandsContainsFalse) {
                    return EvaluationResult.TRUE;
                } else {
                    return EvaluationResult.FALSE;
                }
            case OR:
                if (operandsContainsTrue) {
                    return EvaluationResult.TRUE;
                } else if (operandsContainsUndefined) {
                    return EvaluationResult.UNDEFINED;
                } else {
                    return EvaluationResult.FALSE;
                }
            case NOT:
                if (operandsContainsTrue) {
                    return EvaluationResult.FALSE;
                } else if (operandsContainsFalse) {
                    return EvaluationResult.TRUE;
                } else {
                    return EvaluationResult.UNDEFINED;
                }
            default:
                throw new RuntimeException("Not all cases covered");
        }
    }

    @Override
    public void clean() {
        receivedCount = 0;
        operandsContainsTrue = false;
        operandsContainsFalse = false;
        operandsContainsUndefined = false;
    }

    @Override
    public int getLevel() {
        return level;
    }

    public Set<Node> getChildren() {
        return children;
    }

    public void removeChild(Node child) {
        children.remove(child);
        operandsCount--;
        updateLevels();
    }

    public void addChild(Node child) {
        children.add(child);
        operandsCount++;
        updateLevels();
    }

    public boolean operandsEmpty() {
        return receivedCount == operandsCount;
    }

    public Operator getOperator() {
        return operator;
    }

    public void addOperandResult(int id, EvaluationResult change) {
        // Assume every operand id is only added once through this method
        receivedCount++;
        if (receivedCount > operandsCount) {
            throw new RuntimeException("To many operands");
        }
        switch (change) {
            case TRUE:
                operandsContainsTrue = true;
                break;
            case FALSE:
                operandsContainsFalse = true;
                break;
            case UNDEFINED:
                operandsContainsUndefined = true;
                break;
        }
    }

    /**
     * Updates the level of this node based on its child nodes and propagates the new level to its parent nodes which also update
     * @return The new maximum level of this node and all its parent nodes
     */
    public int updateLevels() {
        int max = children.stream().mapToInt(Node::getLevel).max().orElse(0) + 1;
        this.level = max;
        for (var parent : getParents()) {
            int l = parent.updateLevels();
            if (l > max) {
                max = l;
            }
        }
        return max;
    }

    /**
     * Updates propagation on demand -> lets all its children forget them and only keep one
     */
    public void updatePoD() {
        if (operator == Operator.AND) {
            var iter = children.iterator();
            keep = iter.next();
            while (iter.hasNext()) {
                var child = iter.next();
                child.removeParent(this);
            }
        }
    }
}

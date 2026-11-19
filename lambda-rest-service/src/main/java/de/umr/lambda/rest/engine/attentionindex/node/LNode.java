package de.umr.lambda.rest.engine.attentionindex.node;

import de.umr.expressions.definition.Expression;
import de.umr.lambda.rest.engine.attentionindex.EvaluationResult;

public class LNode extends Node {
    EvaluationResult result;

    public LNode(Expression predicate) {
        super(predicate);
        this.result = EvaluationResult.UNDEFINED;
    }

    public void setResult(EvaluationResult result) {
        this.result = result;
    }

    @Override
    public EvaluationResult evaluate() {
        return result;
    }

    @Override
    public void clean() {
        result = EvaluationResult.UNDEFINED;
    }

    @Override
    public int getLevel() {
        return 0;
    }

}

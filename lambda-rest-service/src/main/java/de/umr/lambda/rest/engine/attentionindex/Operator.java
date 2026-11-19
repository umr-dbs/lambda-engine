package de.umr.lambda.rest.engine.attentionindex;

import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.logical.And;
import de.umr.expressions.definition.logical.Not;
import de.umr.expressions.definition.logical.Or;

public enum Operator {
    AND,
    OR,
    NOT;

    public static Operator of(Expression expr) {
        if (expr instanceof And) {
            return AND;
        } else if (expr instanceof Or) {
            return OR;
        } else if (expr instanceof Not) {
            return NOT;
        } else {
            throw new RuntimeException("No such operator: " + expr);
        }
    }

    public Expression newOfKind(Expression... expressions) {
        switch (this) {
            case AND:
                return new And(expressions);
            case OR:
                return new Or(expressions);
            case NOT:
                return new Not(expressions[0]);
        }
        throw new RuntimeException("Unreachable");
    }
}

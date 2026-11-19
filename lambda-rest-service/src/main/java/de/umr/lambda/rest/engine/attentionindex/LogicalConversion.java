package de.umr.lambda.rest.engine.attentionindex;

import de.umr.expressions.definition.Expression;
import de.umr.expressions.definition.logical.*;
import de.umr.expressions.definition.predicate.Greater;
import de.umr.expressions.definition.predicate.GreaterEq;
import de.umr.expressions.definition.predicate.Less;
import de.umr.expressions.definition.predicate.LessEq;

import java.util.stream.Collectors;

public class LogicalConversion {
    /**
     * Removes subexpression by making use of idempotence. (eg And(a, a, b) becomes And(a, b))
     * @param expression The expression
     * @return An expression free of unnecessary doubles
     */
    public static Expression removeByIdempotence(Expression expression) {
        if (expression.isPredicate()) {
            return expression;
        }
        if (expression instanceof Not) {
            return new Not(removeByIdempotence(expression.getInput(0)));
        } else {
            var children = expression
                    .getChildExpressions()
                    .stream()
                    .distinct()
                    .collect(Collectors.toList());
            var result = new Expression[children.size()];
            for (int i = 0; i < result.length; i++) {
                result[i] = children.get(i);
            }
            return newOfKind(expression, result);
        }
    }

    /**
     * All predicates that are being negated will be flipped (eg Not(x >= 5) becomes (x < 5))
     * @param expression The expression of which to flip the predicates
     * @return The expression in which all predicates that could be flipped, are flipped
     */
    public static Expression flipPredicates(Expression expression) {
        if (expression.isPredicate()) {
            return expression;
        }
        if (expression instanceof Not) {
            var child = expression.getChildExpressions().get(0);
            if (child.isPredicate()) {
                return flipPredicate(child);
            } else {
                return new Not(flipPredicate(child));
            }
        } else {
            var children = flipPredicatesOfChildren(expression);
            return newOfKind(expression, children);
        }
    }

    private static Expression flipPredicate(Expression expression) {
        if (expression instanceof Greater) {
            var left = expression.getInput(0);
            var right = expression.getInput(1);
            return new LessEq(left, right);
        } else if (expression instanceof Less) {
            var left = expression.getInput(0);
            var right = expression.getInput(1);
            return new GreaterEq(left, right);
        } else if (expression instanceof LessEq) {
            var left = expression.getInput(0);
            var right = expression.getInput(1);
            return new Greater(left, right);
        } else if (expression instanceof GreaterEq) {
            var left = expression.getInput(0);
            var right = expression.getInput(1);
            return new Less(left, right);
        } else if (expression instanceof True) {
            return new False();
        } else if (expression instanceof False) {
            return new True();
        } else {
            return new Not(expression);
        }
    }

    /**
     * Uses logical laws to bring the expression into a normal form
     * @param expression The expression which to convert
     * @return Expression which only consists of "AND" and "OR" connections with "NOT" at the lowest level
     */
    public static Expression pushNotDown(Expression expression) {
        if (expression.isPredicate()) {
            return expression;
        }
        if (expression instanceof Not) {
            var child = expression.getChildExpressions().get(0);
            return negateExpression(child);
        } else {
            var children = convertChildren(expression);
            return newOfKind(expression, children);
        }
    }

    private static Expression negateExpression(Expression expression) {
        var childExpressions = expression.getChildExpressions();
        var negatedChildren = childExpressions.stream().map(Not::new).toArray(Expression[]::new);
        if (expression instanceof Or) {
            return new And(negatedChildren);
        } else if (expression instanceof And) {
            return new Or(negatedChildren);
        } else if (expression instanceof Not) {
            return pushNotDown(childExpressions.get(0));
        }
        throw new RuntimeException("No such logical operator: " + expression);
    }

    private static Expression newOfKind(Expression expression, Expression[] childExpressions) {
        if (expression instanceof Or) {
            return new Or(childExpressions);
        } else if (expression instanceof And) {
            return new And(childExpressions);
        } else if (expression instanceof Not) {
            return new Not(childExpressions[0]);
        }
        throw new RuntimeException("No such logical operator: " + expression);
    }

    private static Expression[] convertChildren(Expression expression) {
        var children = expression.getChildExpressions();
        var result = new Expression[children.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = pushNotDown(children.get(i));
        }
        return result;
    }

    private static Expression[] flipPredicatesOfChildren(Expression expression) {
        var children = expression.getChildExpressions();
        var result = new Expression[children.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = flipPredicates(children.get(i));
        }
        return result;
    }
}

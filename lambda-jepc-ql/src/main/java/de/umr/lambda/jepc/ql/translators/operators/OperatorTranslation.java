package de.umr.lambda.jepc.ql.translators.operators;

import de.umr.jepc.v2.api.epa.EPA;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.jepc.ql.translators.Translation;
import de.umr.lambda.ql.operators.LogicalOperator;

public interface OperatorTranslation<O extends LogicalOperator> extends Translation<O> {

    /**
     * Translates the given operator to a physical operator.
     *
     * @param operator the logical operator
     * @return the physical operator translation
     */
    EPA translate(O operator, QueryCompiler compiler);
    
}

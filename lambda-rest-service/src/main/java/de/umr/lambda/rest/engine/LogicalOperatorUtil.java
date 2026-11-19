package de.umr.lambda.rest.engine;

import de.umr.event.schema.EventSchema;
import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Selection;

public class LogicalOperatorUtil {
    public static EventSchema extractSchemaFromFromClause(LogicalOperator logicalOperator){
        if(logicalOperator instanceof From){
            return logicalOperator.getSchema();
        }
        return logicalOperator.getInputCount() == 0 ? null : extractSchemaFromFromClause(logicalOperator.getInput(0));
    }

    public static String extractNameFromFromClause(LogicalOperator logicalOperator){
        if(logicalOperator instanceof From){
            return ((From) logicalOperator).getName();
        }
        return logicalOperator.getInputCount() == 0 ? null : extractNameFromFromClause(logicalOperator.getInput(0));
    }
}

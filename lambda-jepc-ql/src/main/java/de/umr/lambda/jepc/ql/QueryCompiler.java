package de.umr.lambda.jepc.ql;

import java.util.HashMap;
import java.util.Map;
import java.util.ServiceLoader;

import de.umr.jepc.v2.api.epa.EPA;
import de.umr.lambda.jepc.ql.translators.operators.OperatorTranslation;
import de.umr.lambda.ql.operators.LogicalOperator;

//public class Compiler implements LogicalQueryCompiler, ExpressionCompiler {
public class QueryCompiler {


    private static final Map<Class<? extends LogicalOperator>, OperatorTranslation<?>> operatorTranslations = new HashMap<>();

    static {
    	reloadTranslations();
    }
    
    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static void reloadTranslations() {
    	ServiceLoader<OperatorTranslation> osl = ServiceLoader.load(OperatorTranslation.class);
    	for ( OperatorTranslation t : osl ) {
    		operatorTranslations.put(t.getSourceClass(), t);
    	}
    }
    
    public QueryCompiler() {
    }

    public <T extends LogicalOperator> EPA compile(T operator) {
    	@SuppressWarnings("unchecked")
    	OperatorTranslation<T> t = (OperatorTranslation<T>) operatorTranslations.get(operator.getClass());
    	if ( t != null ) {
    		return t.translate(operator, this);
    	}
    	else {
    		throw new RuntimeException("Translator not found for " + operator.getClass());
    	}
    }
}



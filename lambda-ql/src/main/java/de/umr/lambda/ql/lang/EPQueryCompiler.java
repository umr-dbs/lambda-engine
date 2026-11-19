package de.umr.lambda.ql.lang;

import java.util.ArrayList;
import java.util.List;

import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.TokenStream;

import de.umr.event.schema.SchemaProvider;
import de.umr.expressions.translation.ExpressionTranslator;
import de.umr.lambda.ql.lang.generated.EPQLLexer;
import de.umr.lambda.ql.lang.generated.EPQLParser;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor.Context;
import de.umr.lambda.ql.lang.visitor.StartVisitor;
import de.umr.lambda.ql.operators.LogicalOperator;

/**
 * 
 */
public class EPQueryCompiler {
	
	
	/**
     * Error handler
     */
    private static class DescriptiveErrorListener extends BaseErrorListener {

    	private final String queryString;
    	
        private final List<QueryParseException> errors = new ArrayList<>();
        
        /**
		 * Creates a new DescriptiveErrorListener instance
		 * @param queryString
		 */
		public DescriptiveErrorListener(String queryString) {
			this.queryString = queryString;
		}

		/**
		 * @{inheritDoc}
		 */
		@Override
		public String toString() {
			return String.format("DescriptiveErrorListener [queryString=%s]", this.queryString);
		}

		@Override
        public void syntaxError(Recognizer<?, ?> recognizer, Object offendingSymbol,
                                int line, int charPositionInLine,
                                String msg, RecognitionException e) {

            errors.add( new QueryParseException("Syntax error at line "+ line + ":" +charPositionInLine + " in query: \"" + queryString + "\": " + msg + ".", e) );
        }
    }
	
    
    private static final FunctionMapping FUNCTION_MAPPING = new FunctionMapping(ExpressionTranslator.INSTANCE.getAvailableExpressions());
	
	
	public static LogicalOperator compileQuery( String queryString, SchemaProvider schemaProvider ) throws QueryParseException {
		
		CharStream charStream = CharStreams.fromString(queryString);
        EPQLLexer lexer = new EPQLLexer(charStream);
        TokenStream tokens = new CommonTokenStream(lexer);
        EPQLParser parser = new EPQLParser(tokens);

        DescriptiveErrorListener errorListener = new DescriptiveErrorListener(queryString);
        lexer.removeErrorListeners();
        parser.removeErrorListeners();
        lexer.addErrorListener(errorListener);
        parser.addErrorListener(errorListener);
        
        StartVisitor visitor = new StartVisitor(new Context(schemaProvider,FUNCTION_MAPPING));
        LogicalOperator result = visitor.visit(parser.start());
        
        if ( errorListener.errors.isEmpty() )
        	return result;
        else if ( errorListener.errors.size() == 1 )
        	throw errorListener.errors.get(0);
        else {
        	QueryParseException qpe = new QueryParseException("Multiple errors occured during query parsing.");
        	errorListener.errors.forEach(qpe::addSuppressed);
        	throw qpe;
        }
	}
}


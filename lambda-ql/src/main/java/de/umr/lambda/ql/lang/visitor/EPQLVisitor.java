package de.umr.lambda.ql.lang.visitor;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import de.umr.event.schema.SchemaProvider;
import de.umr.lambda.ql.lang.FunctionMapping;
import de.umr.lambda.ql.lang.generated.EPQLBaseVisitor;
import de.umr.lambda.ql.lang.generated.EPQLParser.VariableContext;


/**
 * 
 */
public abstract class EPQLVisitor<T> extends EPQLBaseVisitor<T> {
	
	public final static class Context {
		private final AtomicLong columnCounter = new AtomicLong();
		private final FunctionMapping functionMapping;
		private final SchemaProvider schemaProvider;
		
		/**
		 * Creates a new Context instance
		 * @param schemaProvider
		 */
		public Context(SchemaProvider schemaProvider, FunctionMapping functionMapping) {
			this.schemaProvider = schemaProvider;
			this.functionMapping = functionMapping;
		}
		
		public String nextColumnName() {
			return "UNNAMED_COLUMN_" + columnCounter.incrementAndGet();
		}
		
		public SchemaProvider getSchemaProvider() {
			return schemaProvider;
		}

		public FunctionMapping getFunctionMapping() {
			return this.functionMapping;
		}
	}
	
	private final Context context;
	

	/**
	 * Creates a new EPQLVisitor instance
	 * @param columnCounter
	 */
	protected EPQLVisitor(Context ctx) {
		this.context = ctx;
	}
	
	protected final Context getGlobalContext() {
		return context;
	}
	
 	protected final List<String> parseVariables( List<VariableContext> vars ) {
 		return vars.stream().map(this::parseVariable).collect(Collectors.toList());
 	}
	
	protected final String parseVariable( VariableContext actx ) {
		String name = actx.varkeywords() != null ? actx.varkeywords().getText() : actx.name.getText();
		return actx.prefix != null 
				? actx.prefix.getText() + "." + name 
				: name;
	}
	

}

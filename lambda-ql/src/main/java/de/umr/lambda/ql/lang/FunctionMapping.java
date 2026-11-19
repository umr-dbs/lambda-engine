package de.umr.lambda.ql.lang;

import java.util.AbstractMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import de.umr.expressions.definition.Expression;
import de.umr.expressions.translation.ExpressionDescription;

/**
 * 
 */
public final class FunctionMapping {

	private static class FunctionKey {

		private final String	name;
		private final int		argCount;

		/**
		 * Creates a new FunctionKey instance
		 * 
		 * @param name
		 * @param argCount
		 */
		public FunctionKey(String name, int argCount) {
			this.name = name;
			this.argCount = argCount;
		}

		/**
		 * @{inheritDoc}
		 */
		@Override
		public int hashCode() {
			final int prime = 31;
			int result = 1;
			result = prime * result + this.argCount;
			result = prime * result + ((this.name == null) ? 0 : this.name.hashCode());
			return result;
		}

		/**
		 * @{inheritDoc}
		 */
		@Override
		public boolean equals(Object obj) {
			if ( this == obj )
				return true;
			if ( obj == null )
				return false;
			if ( getClass() != obj.getClass() )
				return false;
			FunctionKey other = (FunctionKey) obj;
			if ( this.argCount != other.argCount )
				return false;
			if ( this.name == null ) {
				if ( other.name != null )
					return false;
			}
			else if ( !this.name.equals(other.name) )
				return false;
			return true;
		}

	}

	private static Map.Entry<FunctionKey, Function<List<Expression>, ? extends Expression>> create(String name,
			int argCount, Function<List<Expression>, ? extends Expression> factory) {
		return new AbstractMap.SimpleEntry<>(new FunctionKey(name.toLowerCase(), argCount), factory);
	}
	
	private static final Logger log = LogManager.getLogger(FunctionMapping.class);

	private final Map<FunctionKey, Function<List<Expression>, ? extends Expression>>		generic			= new HashMap<>();
	
	public FunctionMapping( List<ExpressionDescription<? extends Expression>> functions ) {
		log.info("Loading function mappings.");
		
		for ( ExpressionDescription<? extends Expression> d : functions ) {
			log.debug("Discovered function {}." , d);
			
			for ( String name : d.getLanguageNames() ) {
				Map.Entry<FunctionKey, Function<List<Expression>, ? extends Expression>> entry = 
						create(name, d.getArgumentCount(), d.getFactory());
				
				Object repl = null;
				switch ( d.getLanguageIntegration() ) {
					case BY_NAME:
						repl = generic.put(entry.getKey(), entry.getValue());
						break;
					case NATIVE:
						break;
					default:
						throw new IllegalArgumentException("Unknown integration type: " + d.getLanguageIntegration() + " for function " + d);
				}
				if ( repl != null )
					throw new IllegalArgumentException("Duplicate function name: " + name);
			}
		}
	}

	public Expression getGenericFunction(String name, List<Expression> args) {
		FunctionKey k = new FunctionKey(name.toLowerCase(), args.size());

		Function<List<Expression>, ? extends Expression> def = generic.get(k);
		if ( def == null ) {
			// Try varargs
			k = new FunctionKey(name.toLowerCase(), -1);
			def = generic.get(k);
		}

		if ( def != null )
			return def.apply(args);
		else
			throw new QueryParseException("Unknown function: \"" + name + "/" + args.size() + "\".");
	}
}

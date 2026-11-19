/**
 * 
 */
package de.umr.lambda.jepc.ql.translators.operators;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import org.kohsuke.MetaInfServices;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Projection;
import de.umr.jepc.v2.api.epa.Projection.AttributeProjection;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Renaming;

/**
 * @author koerberm
 *
 */
@MetaInfServices
public class RenamingTranslation implements OperatorTranslation<Renaming> {

	/**
	 * @{inheritDoc}
	 */
	@Override
	public EPA translate(Renaming operator, QueryCompiler compiler) {
		
		List<AttributeProjection> ps = new ArrayList<>();
		Map<String,String> renamings = new HashMap<>();
		for ( Entry<String, String> e: operator.getRenaming().entrySet() ) {
			renamings.put(e.getKey(), e.getValue());
		}
		
		EventSchema schema = operator.getInput().getSchema();
		for ( Attribute a : schema ) {
			if ( renamings.containsKey(a.getName())) {
				// TODO: What to do with qualifier?
				ps.add( new AttributeProjection(renamings.get(a.getName()), a.getQualifier(), new Variable(a.getQualifiedName())));
			}
			else {
				ps.add( new AttributeProjection(a.getName(), a.getQualifier(), new Variable(a.getQualifiedName())));
			}
		}
		
		return new Projection(compiler.compile(operator.getInput()), 
			ps.toArray(new AttributeProjection[ps.size()]));
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Class<Renaming> getSourceClass() {
		return Renaming.class;
	}
	
	

}

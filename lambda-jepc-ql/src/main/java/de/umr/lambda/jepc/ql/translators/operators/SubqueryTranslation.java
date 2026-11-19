package de.umr.lambda.jepc.ql.translators.operators;

import java.util.ArrayList;
import java.util.List;

import org.kohsuke.MetaInfServices;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.atomic.Variable;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Projection;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Subquery;

/**
 * @author amorgen
 * 27.03.2019 16:40
 */
@MetaInfServices
public class SubqueryTranslation implements OperatorTranslation<Subquery> {

    @Override
    public EPA translate(Subquery operator, QueryCompiler compiler) {
        if(operator.getIdentifier() == null)
            return compiler.compile(operator.getInput());
        else {
            String qualifier = operator.getIdentifier();
            List<Projection.AttributeProjection> attributeProjections = new ArrayList<>();
            EventSchema schema = operator.getInput().getSchema();
            for (Attribute attribute : schema) {
                attributeProjections.add(new Projection.AttributeProjection(attribute.getName(), qualifier, new Variable(attribute.getQualifiedName())));
            }
            return new Projection(compiler.compile(operator.getInput()), attributeProjections.toArray(new Projection.AttributeProjection[attributeProjections.size()]));
        }
    }

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Class<Subquery> getSourceClass() {
		return Subquery.class;
	}

    
    
}

package de.umr.lambda.jepc.ql.translators.operators;

import java.util.ArrayList;
import java.util.List;

import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Projection.AttributeProjection;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Projection;
import de.umr.lambda.ql.operators.Projection.ProjectionAttribute;

/**
 * @author amorgen
 * 22.02.2019 13:31
 */
@MetaInfServices
public class ProjectionTranslation implements OperatorTranslation<Projection> {

    @Override
    public EPA translate(Projection operator, QueryCompiler compiler) {
        List<AttributeProjection> attributeProjections = new ArrayList<>();

        for ( ProjectionAttribute pa : operator.getProjections() ) {
        	attributeProjections.add(new AttributeProjection(pa.getName(), pa.getExpression()));
        }
        
        return new de.umr.jepc.v2.api.epa.Projection(
                compiler.compile(operator.getInput()),
                attributeProjections.toArray(new AttributeProjection[0])
        );
    }

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Class<de.umr.lambda.ql.operators.Projection> getSourceClass() {
		return Projection.class;
	}
    
    

}

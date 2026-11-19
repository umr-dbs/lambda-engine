package de.umr.lambda.jepc.ql.translators.operators;

import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.api.epa.Stream;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.From;

@MetaInfServices
public class FromTranslation implements OperatorTranslation<From> {

    @Override
    public Stream translate(From operator, QueryCompiler compiler) {
        return new Stream(operator.getName());
    }

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Class<From> getSourceClass() {
		return From.class;
	}
    
    

}

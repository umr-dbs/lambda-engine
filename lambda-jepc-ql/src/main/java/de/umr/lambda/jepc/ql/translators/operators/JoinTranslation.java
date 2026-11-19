package de.umr.lambda.jepc.ql.translators.operators;

import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.api.epa.Correlator;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Join;

@MetaInfServices
public class JoinTranslation implements OperatorTranslation<Join>  {

    @Override
    public Correlator translate(Join operator, QueryCompiler compiler) {

        return new Correlator(
                compiler.compile(operator.getLeft()),
                compiler.compile(operator.getRight()),
                operator.getPredicate());
    }

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Class<Join> getSourceClass() {
		return Join.class;
	}
}

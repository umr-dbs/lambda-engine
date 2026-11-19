package de.umr.lambda.jepc.ql.translators.operators;

import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.api.epa.Filter;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Selection;

/**
 * @author amorgen
 * 20.02.2019 15:42
 */
@MetaInfServices
public class SelectionTranslation implements OperatorTranslation<Selection>{

    @Override
    public Filter translate(Selection operator, QueryCompiler compiler) {
        return new Filter(
                compiler.compile(operator.getInput()),
                operator.getExpression());
    }

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Class<Selection> getSourceClass() {
		return Selection.class;
	}
    
    

}

package de.umr.lambda.jepc.ql.translators.operators;

import de.umr.expressions.definition.logical.True;
import de.umr.jepc.v2.api.epa.EPA;
import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.api.epa.Correlator;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.CrossProduct;

@MetaInfServices
public class CrossProductTranslation implements OperatorTranslation<CrossProduct> {

    @Override
    public EPA translate(CrossProduct operator, QueryCompiler compiler) {
        return new Correlator(
                compiler.compile(operator.getInput(0)),
                compiler.compile(operator.getInput(1)),
                new True());
    }

    @Override
    public Class<CrossProduct> getSourceClass() {
        return CrossProduct.class;
    }
}

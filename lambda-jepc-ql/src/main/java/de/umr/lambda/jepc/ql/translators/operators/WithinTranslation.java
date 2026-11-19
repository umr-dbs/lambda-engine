package de.umr.lambda.jepc.ql.translators.operators;

import de.umr.jepc.v2.api.epa.EPA;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Within;
import org.kohsuke.MetaInfServices;

@MetaInfServices
public class WithinTranslation implements OperatorTranslation<Within> {

    @Override
    public Class<Within> getSourceClass() {
        return Within.class;
    }

    @Override
    public EPA translate(Within operator, QueryCompiler compiler) {
        return new de.umr.jepc.v2.addons.epa.Within(
                compiler.compile(operator.getInput(0)),
                operator.getStart(), operator.getEnd()
        );
    }
}

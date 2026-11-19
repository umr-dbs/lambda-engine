package de.umr.lambda.jepc.ql.translators.operators;

import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Stream;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Match;
import org.kohsuke.MetaInfServices;

@MetaInfServices
public class MatchTranslation implements OperatorTranslation<Match>{
    @Override
    public EPA translate(Match operator, QueryCompiler compiler) {
        return new Stream(operator.getName());
    }

    @Override
    public Class<Match> getSourceClass() {
        return Match.class;
    }
}

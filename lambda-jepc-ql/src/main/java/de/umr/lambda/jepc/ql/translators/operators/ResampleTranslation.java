package de.umr.lambda.jepc.ql.translators.operators;

import de.umr.jepc.v2.api.epa.EPA;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Resampler;
import org.kohsuke.MetaInfServices;

import java.util.List;
import java.util.stream.Collectors;

@MetaInfServices
public class ResampleTranslation implements OperatorTranslation<Resampler> {

    @Override
    public Class<Resampler> getSourceClass() {
        return Resampler.class;
    }

    @Override
    public de.umr.jepc.v2.addons.epa.resampling.Resampler translate(Resampler operator, QueryCompiler compiler) {
        EPA input = compiler.compile(operator.getInput(0));
        List<de.umr.jepc.v2.addons.epa.resampling.Resampler.FieldInterpolation> interpolations = translate(operator.getInterpolations());
        if (operator.getReferenceTimestamp().isPresent()) {
            return new de.umr.jepc.v2.addons.epa.resampling.Resampler(input, operator.getInterval(), operator.getReferenceTimestamp().get(), interpolations);
        } else return new de.umr.jepc.v2.addons.epa.resampling.Resampler(input, operator.getInterval(), interpolations);

    }

    private List<de.umr.jepc.v2.addons.epa.resampling.Resampler.FieldInterpolation> translate(List<Resampler.FieldInterpolation> interpolations) {
        return interpolations.stream().map(in -> {
            switch (in.getMethod()) {
                case LINEAR:
                    return new de.umr.jepc.v2.addons.epa.resampling.Resampler.FieldInterpolation(in.getAttribute(), de.umr.jepc.v2.addons.epa.resampling.Resampler.FieldInterpolation.InterpolationMethod.LINEAR);
                case LVCF:
                    return new de.umr.jepc.v2.addons.epa.resampling.Resampler.FieldInterpolation(in.getAttribute(), de.umr.jepc.v2.addons.epa.resampling.Resampler.FieldInterpolation.InterpolationMethod.LVCF);
                default: throw new IllegalArgumentException("Interpolation method not supported by JEPC: " + in.getMethod());
            }
        }).collect(Collectors.toList());
    }
}

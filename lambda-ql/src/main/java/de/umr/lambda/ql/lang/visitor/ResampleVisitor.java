package de.umr.lambda.ql.lang.visitor;

import de.umr.lambda.ql.lang.visitor.expressions.TimeExpressionVisitor;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Resampler;
import de.umr.lambda.ql.operators.Resampler.FieldInterpolation.InterpolationMethod;

import java.util.List;
import java.util.stream.Collectors;

import static de.umr.lambda.ql.lang.generated.EPQLParser.*;

public class ResampleVisitor extends EPQLVisitor<Resampler> {
    private final LogicalOperator input;

    /**
     * Creates a new ResampleVisitor instance
     * @param ctx
     */
    protected ResampleVisitor(Context ctx, LogicalOperator input) {
        super(ctx);
        this.input = input;
    }

    @Override
    public Resampler visitResamplingClause(ResamplingClauseContext ctx) {
        final TimeExpressionVisitor tev = new TimeExpressionVisitor(getGlobalContext());

        final long interval = tev.visitTimeNumber(ctx.interval);

        final Resampler resampler;
        if (ctx.referenceTimestamp != null) {
            final long referenceTimestamp = tev.visitTimeNumber(ctx.referenceTimestamp);
            resampler = new Resampler(input, interval, referenceTimestamp);
        } else resampler = new Resampler(input, interval);

        if (ctx.inFieldClause() != null) {
            List<Resampler.FieldInterpolation> interpolations = ctx.inFieldClause().inFieldList().inField().stream()
                    .map(fi -> {
                        InterpolationMethod method = Resampler.FieldInterpolation.InterpolationMethod.LVCF;
                        if (fi.type.LINEAR() != null) {
                            method = Resampler.FieldInterpolation.InterpolationMethod.LINEAR;
                        }
                        return new Resampler.FieldInterpolation(parseVariable(fi.name), method);
                    }).collect(Collectors.toList());

            resampler.setInterpolations(interpolations);
        }

        return resampler;
    }
}

package de.umr.lambda.ql.lang.visitor.pattern;

import de.umr.lambda.ql.lang.generated.EPQLParser.MeasureAttributeFuncContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.MeasureAttributePlainContext;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor;
import de.umr.lambda.ql.operators.pattern.MeasureAttribute;
import de.umr.lambda.ql.operators.pattern.MeasureAttribute.MeasureFunction;


/**
 * 
 */
public class MeasuresVisitor extends EPQLVisitor<MeasureAttribute> {

	/**
	 * Creates a new MeasuresVisitor instance
	 * @param ctx
	 */
	public MeasuresVisitor(Context ctx) {
		super(ctx);
	}
	
	

	/**
	 * @{inheritDoc}
	 */
	@Override
	public MeasureAttribute visitMeasureAttributeFunc(MeasureAttributeFuncContext ctx) {
		MeasureFunction mf = MeasureFunction.valueOf(ctx.op.getText().toUpperCase());
		return new MeasureAttribute(ctx.symbol.getText(), ctx.attr.getText(), ctx.rename.getText(), mf);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public MeasureAttribute visitMeasureAttributePlain(MeasureAttributePlainContext ctx) {
		return new MeasureAttribute(ctx.symbol.getText(), ctx.attr.getText(), ctx.rename.getText());
	}
}

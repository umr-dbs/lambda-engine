package de.umr.lambda.ql.lang.visitor.expressions;

import de.umr.lambda.ql.lang.generated.EPQLParser.TimeCalcContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.TimeConstantContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.TimeNowContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.TimeNumberContext;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor;


/**
 * 
 */
public class TimeExpressionVisitor extends EPQLVisitor<Long> {

	/**
	 * Creates a new TimeExpressionVisitor instance
	 * @param ctx
	 */
	public TimeExpressionVisitor(Context ctx) {
		super(ctx);
	}
	
	

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Long visitTimeCalc(TimeCalcContext ctx) {
		Long left  = visit(ctx.left);
		Long right = visit(ctx.right);
		
		if ( ctx.ADD() != null )
			return left + right;
		else 
			return left - right;
	}



	/**
	 * @{inheritDoc}
	 */
	@Override
	public Long visitTimeNow(TimeNowContext ctx) {
		return System.currentTimeMillis();
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Long visitTimeConstant(TimeConstantContext ctx) {
		return visitTimeNumber(ctx.timeNumber());
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Long visitTimeNumber(TimeNumberContext ctx) {
		Double time = Double.parseDouble(ctx.num.getText());
		if ( ctx.sec != null ) {
			time *= 1000;
		}
		else if ( ctx.min != null ) {
			time *= (60* 1000);
		}
		else if ( ctx.hour != null ) {
			time *= (60 * 60 * 1000);
		}
		else if ( ctx.day != null ) {
			time *= (24 * 60 * 60 * 1000);
		}
		else if ( ctx.week != null ) {
			time *= (7 * 24 * 60 * 60 * 1000);
		}
		return time.longValue();
	}
	
	

}

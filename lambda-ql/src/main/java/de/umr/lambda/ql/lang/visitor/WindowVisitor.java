package de.umr.lambda.ql.lang.visitor;

import de.umr.lambda.ql.lang.QueryParseException;
import de.umr.lambda.ql.lang.generated.EPQLParser.WindowClauseContext;
import de.umr.lambda.ql.lang.visitor.expressions.TimeExpressionVisitor;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.WindowGrouping;
import de.umr.lambda.ql.operators.windows.JumpingWindow;
import de.umr.lambda.ql.operators.windows.JumpingWindow.Type;
import de.umr.lambda.ql.operators.windows.Window;


/**
 * 
 */
public class WindowVisitor extends EPQLVisitor<WindowGrouping> {
	
	private final LogicalOperator input;

	/**
	 * Creates a new WithinVisitor instance
	 * @param ctx
	 */
	public WindowVisitor(Context ctx, LogicalOperator input) {
		super(ctx);
		this.input = input;
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public WindowGrouping visitWindowClause(WindowClauseContext ctx) {
		Window window = null;
		if ( ctx.count != null ) {
			if ( ctx.countJump == null ) 
				window = new JumpingWindow(Type.COUNT, Long.parseLong(ctx.count.getText()));
			else
				window = new JumpingWindow(Type.COUNT, Long.parseLong(ctx.count.getText()), Long.parseLong(ctx.countJump.getText()));
		}
		else if ( ctx.time != null ) {
			TimeExpressionVisitor tev = new TimeExpressionVisitor(getGlobalContext());
			
			if ( ctx.timeJump == null )
				window = new JumpingWindow(Type.TIME, tev.visitTimeNumber(ctx.time));
			else
				window = new JumpingWindow(Type.TIME, tev.visitTimeNumber(ctx.time), tev.visitTimeNumber(ctx.timeJump));
			
		}
		else {
			throw new QueryParseException("Illegal window definition: " + ctx.getText());
		}
		return new WindowGrouping(input, window);
	}

	
	

}

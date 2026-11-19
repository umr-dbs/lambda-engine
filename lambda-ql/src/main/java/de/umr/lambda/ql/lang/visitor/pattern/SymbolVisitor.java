package de.umr.lambda.ql.lang.visitor.pattern;

import de.umr.lambda.ql.lang.generated.EPQLParser.SymbolDefinitionContext;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor;
import de.umr.lambda.ql.lang.visitor.expressions.ExpressionVisitor;
import de.umr.lambda.ql.operators.pattern.Symbol;


/**
 * 
 */
public class SymbolVisitor extends EPQLVisitor<Symbol> {
	
	private final ExpressionVisitor ev;

	/**
	 * Creates a new SymbolVisitor instance
	 * @param ctx
	 */
	public SymbolVisitor(Context ctx) {
		super(ctx);
		this.ev = new ExpressionVisitor(ctx, false);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Symbol visitSymbolDefinition(SymbolDefinitionContext ctx) {
		char name = ctx.symbol.getText().charAt(0);
		return new Symbol(name, ev.visit(ctx.exp));
	}
	
	

}

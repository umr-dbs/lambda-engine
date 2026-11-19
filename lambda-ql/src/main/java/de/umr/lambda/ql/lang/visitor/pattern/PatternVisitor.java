package de.umr.lambda.ql.lang.visitor.pattern;

import java.util.List;
import java.util.stream.Collectors;

import de.umr.lambda.ql.lang.generated.EPQLParser.PatternAtomContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.PatternAtomListContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.PatternClauseContext;
import de.umr.lambda.ql.lang.generated.EPQLParser.PatternDefinitionContext;
import de.umr.lambda.ql.lang.visitor.EPQLVisitor;
import de.umr.lambda.ql.operators.pattern.regex.Atom;
import de.umr.lambda.ql.operators.pattern.regex.KleenePlus;
import de.umr.lambda.ql.operators.pattern.regex.KleeneStar;
import de.umr.lambda.ql.operators.pattern.regex.Pattern;
import de.umr.lambda.ql.operators.pattern.regex.Sequence;


/**
 * 
 */
public class PatternVisitor extends EPQLVisitor<Pattern> {

	/**
	 * Creates a new PatternVisitor instance
	 * @param ctx
	 */
	public PatternVisitor(Context ctx) {
		super(ctx);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Pattern visitPatternClause(PatternClauseContext ctx) {
		List<Pattern> pList = ctx.patternDefinition().stream()
				.map(this::visitPatternDefinition)
				.collect(Collectors.toList());
		
		if ( pList.size() == 1 )
			return pList.get(0);
		else
			return new Sequence(pList);
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Pattern visitPatternDefinition(PatternDefinitionContext ctx) {
		if ( ctx.patternAtomList() != null )
			return visitPatternAtomList(ctx.patternAtomList());
		else {
			Pattern result = visitPatternDefinition(ctx.subpattern);
			if ( ctx.asterisk != null ) {
				return new KleeneStar(result);
			}
			else if ( ctx.plus != null ) {
				return new KleenePlus(result);
			}
			else {
				return result;
			}
		}
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Pattern visitPatternAtomList(PatternAtomListContext ctx) {
		
		if ( ctx.patternAtom().size() == 1 )
			return visitPatternAtom(ctx.patternAtom(0) );
		
		else
			return new Sequence(ctx.patternAtom().stream()
					.map(this::visitPatternAtom)
					.collect(Collectors.toList()));
	}

	/**
	 * @{inheritDoc}
	 */
	@Override
	public Pattern visitPatternAtom(PatternAtomContext ctx) {
		char name = ctx.name.getText().charAt(0);
		Atom result = new Atom(name);
		
		if ( ctx.asterisk != null ) {
			return new KleeneStar(result);
		}
		else if ( ctx.plus != null ) {
			return new KleenePlus(result);
		}
		else {
			return result;
		}
	}
	
	
}

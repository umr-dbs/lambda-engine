package de.umr.lambda.jepc.ql.translators.operators;

import java.util.ArrayList;
import java.util.List;

import org.kohsuke.MetaInfServices;

import de.umr.expressions.definition.atomic.Variable;
import de.umr.expressions.definition.bindings.Binding;
import de.umr.expressions.definition.bindings.Bindings;
import de.umr.expressions.definition.compound.spatial.temporal.SpatialMakeTemporalLine;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.PatternMatcher;
import de.umr.jepc.v2.api.epa.pattern.Output;
import de.umr.jepc.v2.api.epa.pattern.Partition;
import de.umr.jepc.v2.api.epa.pattern.regex.Atom;
import de.umr.jepc.v2.api.epa.pattern.regex.KleenePlus;
import de.umr.jepc.v2.api.epa.pattern.regex.KleeneStar;
import de.umr.jepc.v2.api.epa.pattern.regex.Pattern;
import de.umr.jepc.v2.api.epa.pattern.regex.Sequence;
import de.umr.jepc.v2.api.epa.pattern.symbol.Symbol;
import de.umr.jepc.v2.api.epa.pattern.symbol.Symbols;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.PatternMatching;
import de.umr.lambda.ql.operators.pattern.MeasureAttribute;

@MetaInfServices
public class PatternMatchingTranslation implements OperatorTranslation<PatternMatching> {

    @Override
    public EPA translate(PatternMatching operator, QueryCompiler compiler) {
        EPA input = compiler.compile(operator.getInput());
        List<de.umr.lambda.ql.operators.pattern.Symbol> symbolDefinition = operator.getSymbols();
        List<de.umr.lambda.ql.operators.pattern.MeasureAttribute> attributes = operator.getAttributes();

        Symbols jepcSymbols = translateSymbols(symbolDefinition, attributes);

        String[] output = new String[attributes.size()];
        for (int i = 0; i < output.length; i++) {
            output[i] = attributes.get(i).getRenaming();
        }
        Output output1 = new Output(output);
        Pattern pattern = translatePatternDefinition(operator.getPattern());
        
        Partition partition = new Partition(operator.getPartitionByAttributes().toArray(new String[0]));

        return new PatternMatcher(
                input,
                operator.getWithin(),
                jepcSymbols,
                pattern,
                output1,
                partition
        );
    }
    
    /**
	 * @{inheritDoc}
	 */
	@Override
	public Class<PatternMatching> getSourceClass() {
		return PatternMatching.class;
	}



	private Symbols translateSymbols(List<de.umr.lambda.ql.operators.pattern.Symbol> symbolDefinitions,
                                     List<de.umr.lambda.ql.operators.pattern.MeasureAttribute> attributes) {
        int i = 0;
        Symbol[] jepcSymbol = new Symbol[symbolDefinitions.size()];
        for (de.umr.lambda.ql.operators.pattern.Symbol symbolDefinition : symbolDefinitions) {
            char symbol = symbolDefinition.getSymbol();
            List<Binding> bindings = new ArrayList<>();
            for (de.umr.lambda.ql.operators.pattern.MeasureAttribute attribute : attributes) {
                if (attribute.getSymbolName().charAt(0) == symbol) {
                    Binding.BindingTime bindingTime = Binding.BindingTime.INITIAL;
                    Binding binding;
                    if(attribute.getFunction() != null && attribute.getFunction().equals(MeasureAttribute.MeasureFunction.ST_MAKETEMPORALLINE)){
                        bindingTime = Binding.BindingTime.INCREMENTAL;
                        binding = new Binding(attribute.getRenaming(),
                                new SpatialMakeTemporalLine(new Variable(attribute.getAttributeName())),
                                bindingTime);
                    } else if (attribute.getFunction() != null
                            && attribute.getFunction().equals(MeasureAttribute.MeasureFunction.LAST)) {
                        bindingTime = Binding.BindingTime.INCREMENTAL;
                        binding = new Binding(attribute.getRenaming(), new Variable(attribute.getAttributeName()), bindingTime);
                    } else {
                        binding = new Binding(attribute.getRenaming(), new Variable(attribute.getAttributeName()), bindingTime);
                    }
                    bindings.add(binding);
                }
            }
            Bindings fullBindings = new Bindings(bindings.toArray(new Binding[bindings.size()]));
            jepcSymbol[i++] = new Symbol(symbolDefinition.getSymbol(), symbolDefinition.getCondition(), fullBindings);
        }
        return new Symbols(jepcSymbol);
    }

    private Pattern translatePatternDefinition(de.umr.lambda.ql.operators.pattern.regex.Pattern p) {
    	if ( p instanceof de.umr.lambda.ql.operators.pattern.regex.Atom )
    		return new Atom( ((de.umr.lambda.ql.operators.pattern.regex.Atom) p).getSymbol() );
    	else if ( p instanceof de.umr.lambda.ql.operators.pattern.regex.KleeneStar ) {
    		return new KleeneStar( translatePatternDefinition( ((de.umr.lambda.ql.operators.pattern.regex.KleeneStar)p).getInput()));
    	}
    	else if ( p instanceof de.umr.lambda.ql.operators.pattern.regex.KleenePlus ) {
    		return new KleenePlus( translatePatternDefinition( ((de.umr.lambda.ql.operators.pattern.regex.KleenePlus)p).getInput()));
    	}
    	else if ( p instanceof de.umr.lambda.ql.operators.pattern.regex.Sequence ) {
    		List<Pattern> ts = new ArrayList<>();
    		((de.umr.lambda.ql.operators.pattern.regex.Sequence) p).forEach( x -> ts.add(translatePatternDefinition(x)));
    		return new Sequence(ts);
    	}
    	else
    		throw new IllegalArgumentException("Unknown pattern: " + p);
    }
}
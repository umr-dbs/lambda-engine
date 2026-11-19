package de.umr.lambda.jepc.ql.translators.operators;

import java.util.List;
import java.util.stream.Collectors;

import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.addons.epa.Extrapolation.AttributeExtrapolation;
import de.umr.jepc.v2.addons.epa.Extrapolation.ExtrapolationType;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.pattern.Partition;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Extrapolation;

/**
 * @author amorgen
 * 20.02.2019 15:42
 */
@MetaInfServices
public class ExtrapolationTranslation implements OperatorTranslation<Extrapolation>{

    @Override
    public de.umr.jepc.v2.addons.epa.Extrapolation translate(Extrapolation operator, QueryCompiler compiler) {
    	EPA input = compiler.compile(operator.getInput());
    	Partition p = new Partition(operator.getPartitionByAttributes());
    	List<AttributeExtrapolation> aes = translate( operator.getExtrapolations() );
    	return new de.umr.jepc.v2.addons.epa.Extrapolation(input, operator.getDeltaT(), operator.isDeduplicate(), operator.getExtrapolationCondition(), p, aes);
    }
    
    /**
	 * @{inheritDoc}
	 */
	@Override
	public Class<Extrapolation> getSourceClass() {
		return Extrapolation.class;
	}

	private List<AttributeExtrapolation> translate( List<de.umr.lambda.ql.operators.Extrapolation.AttributeExtrapolation> aes ) {
    	return aes.stream().map( x -> {
    		ExtrapolationType type;
    		switch ( x.getType() ) {
    			case LINEAR: type = ExtrapolationType.LINEAR; break;
    			case LVCF: type = ExtrapolationType.LVCF; break;
    			default: throw new IllegalArgumentException("Extrapolation type not supported by JEPC: " + x.getType() );
    		}
    		
    		return new AttributeExtrapolation(x.getAttribute(), type);
    	}).collect( Collectors.toList());
    }

}

package de.umr.lambda.jepc.ql.translators.operators;

import java.util.ArrayList;
import java.util.List;

import org.kohsuke.MetaInfServices;

import de.umr.jepc.v2.api.epa.Aggregator;
import de.umr.jepc.v2.api.epa.aggregates.Aggregate;
import de.umr.jepc.v2.api.epa.aggregates.Average;
import de.umr.jepc.v2.api.epa.aggregates.Count;
import de.umr.jepc.v2.api.epa.aggregates.First;
import de.umr.jepc.v2.api.epa.aggregates.Group;
import de.umr.jepc.v2.api.epa.aggregates.Last;
import de.umr.jepc.v2.api.epa.aggregates.Maximum;
import de.umr.jepc.v2.api.epa.aggregates.Minimum;
import de.umr.jepc.v2.api.epa.aggregates.Stddev;
import de.umr.jepc.v2.api.epa.aggregates.Sum;
import de.umr.jepc.v2.api.epa.aggregates.spatial.TemporalLineStringMerge;
import de.umr.jepc.v2.api.epa.aggregates.spatial.Trajectory;
import de.umr.lambda.jepc.ql.QueryCompiler;
import de.umr.lambda.ql.operators.Aggregation;
import de.umr.lambda.ql.operators.Aggregation.AggregationAttribute;

@MetaInfServices
public class AggregationTranslation implements OperatorTranslation<Aggregation> {

    @Override
    public Aggregator translate(Aggregation operator, QueryCompiler compiler) {
        List<Aggregate> aggregates = new ArrayList<>();

    	for ( String group : operator.getGroupByAttribtues() ) {
    		aggregates.add( new Group(group.toUpperCase()));
    	}
    	
    	if ( operator.isCountAll() ) {
    		// TODO: No count all impl
    		aggregates.add( new Count(operator.getSchema().getAttribute(0).getQualifiedName(), operator.getCountAllColumn().get()));
    	}

        aggregates.addAll( translate(operator.getAggregates()) );
        
        return new Aggregator(
                compiler.compile(operator.getInput()),
                aggregates.toArray(new Aggregate[aggregates.size()])
        );
    }

    /**
	 * @{inheritDoc}
	 */
	@Override
	public Class<Aggregation> getSourceClass() {
		return Aggregation.class;
	}

	private List<Aggregate> translate(List<AggregationAttribute> aggregationAttributes) {
        List<Aggregate> output = new ArrayList<>();
        for (AggregationAttribute aggregationAttribute : aggregationAttributes) {
            switch (aggregationAttribute.getType()) {
                case COUNT:
                    output.add(
                            new Count(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case SUM:
                    output.add(
                            new Sum(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case MAX:
                    output.add(
                            new Maximum(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case MIN:
                    output.add(
                            new Minimum(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case AVG:
                    output.add(
                            new Average(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case STDDEV:
                    output.add(
                            new Stddev(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case FIRST:
                    output.add(
                            new First(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case LAST:
                    output.add(
                            new Last(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case ST_MAKELINE:
                    output.add(
                            new Trajectory(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
                case ST_MERGETEMPORALLINE:
                    output.add(
                            new TemporalLineStringMerge(
                                    aggregationAttribute.getAttributeName(),
                                    aggregationAttribute.getColumnName()
                            )
                    );
                    break;
//                default:
//                    throw new RuntimeException("Aggregation type: " + aggregationAttribute.getType() + " is not supported!");
            }
        }
        return output;
    }
}


//    private List<de.umr.chronicle.engine.AggregationAttribute> translate(List<AggregationAttribute> attr) {
//        List<de.umr.chronicle.engine.AggregationAttribute> result = new ArrayList<>();
//        for (int i = 0; i < attr.size(); i++) {
//            result.add(
//                    new de.umr.chronicle.engine.AggregationAttribute(
//                            attr.get(i).getAttributeName(),
//                            de.umr.chronicle.engine.AggregationAttribute.Aggregate.valueOf(attr.get(i).getType().name())
//                    )
//            );
//        }
//        return result;
//    }
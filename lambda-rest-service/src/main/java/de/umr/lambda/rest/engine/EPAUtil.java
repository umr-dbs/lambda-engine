package de.umr.lambda.rest.engine;

import de.umr.event.schema.EventSchema;
import de.umr.jepc.v2.api.epa.EPA;
import de.umr.jepc.v2.api.epa.Filter;
import de.umr.jepc.v2.api.epa.Stream;
import de.umr.lambda.ql.operators.From;
import de.umr.lambda.ql.operators.LogicalOperator;
import de.umr.lambda.ql.operators.Match;

public class EPAUtil {


    public static boolean removeFilter(EPA epa) {
        Filter filter = getFilterOfEPA(epa);
        Stream stream = getStreamOfEPA(epa);
        EPA parent = findFilterParent(epa);
        if (filter != null
                && stream != null
                && parent != null
                && filter.getInputEPAs() != null
                && filter.getInputEPAs().length == 1
                && filter.getInputEPAs()[0].equals(stream)) {
            parent.setInput(0, filter.getInputEPAs()[0]);
            return true;
        }
        return false;
    }

    public static EventSchema extractEventSchemaFrom(EPA epa) {
        if (epa instanceof From) {
            return ((From) epa).getSchema();
        }
        return epa == null || epa.getInputEPAs().length == 0 ? null : extractEventSchemaFrom(epa.getInputEPAs()[0]);
    }

    public static String extractTagFromEPA(EPA epa) {
        if (epa instanceof From) {
            return ((From) epa).getName();
        }
        return epa == null || epa.getInputEPAs().length == 0 ? null : extractTagFromEPA(epa.getInputEPAs()[0]);
    }

    public static Filter getFilterOfEPA(EPA epa) {
        return (Filter) findFilter(epa);
    }

    public static Stream getStreamOfEPA(EPA epa) {
        if (epa instanceof Stream)
            return (Stream) epa;
        return epa.getInputEPAs().length > 0 ? getStreamOfEPA(epa.getInputEPAs()[0]) : null;
    }

    private static EPA findFilterParent(EPA epa) {
        if (epa == null)
            return null;
        if (epa.getInputEPAs()[0] instanceof Filter
                && epa.getInputEPAs()[0].getInputEPAs()[0] != null
                && epa.getInputEPAs()[0].getInputEPAs()[0] instanceof Stream)
            return epa;
        return epa.getInputEPAs().length > 0 ? findFilterParent(epa.getInputEPAs()[0]) : null;
    }

    private static EPA findFilter(EPA epa) {
        if (epa instanceof Filter && epa.getInputEPAs() != null && epa.getInputEPAs()[0] != null && epa.getInputEPAs()[0] instanceof Stream)
            return epa;
        return epa.getInputEPAs().length > 0 ? findFilter(epa.getInputEPAs()[0]) : null;
    }

    public static Match findBaseMatch(LogicalOperator op) {
        if (op instanceof Match) return (Match) op;
        for (int i = 0; i < op.getInputCount(); i++) {
            LogicalOperator child = op.getInput(i);
            if (child != null) {
                Match found = findBaseMatch(child);
                if (found != null) return found;
            }
        }
        return null;
    }
}

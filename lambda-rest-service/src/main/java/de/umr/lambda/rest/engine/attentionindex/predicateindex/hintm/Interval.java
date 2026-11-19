package de.umr.lambda.rest.engine.attentionindex.predicateindex.hintm;


public interface Interval<Value, ImplClass extends Interval<Value, ImplClass>>
        extends Comparable<ImplClass> {
    LongRange getRange();

    Value getValue();

    ImplClass getUpdatedInterval(Value newValue);

    @Override
    default int compareTo(ImplClass o) {
        return getRange().compareTo(o.getRange());
    }
}

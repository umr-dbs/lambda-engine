package de.umr.lambda.rest.engine.attentionindex;

import de.umr.event.impl.SystemTimeEvent;
import de.umr.event.schema.EventSchema;
import de.umr.expressions.definition.Expression;
import de.umr.lambda.rest.engine.EventSchemaMatchMaker;
import de.umr.jepc.v2.api.bridge.EPACallback;

import java.io.IOException;
import java.util.*;

public class MultiStreamATree {

    private final HashMap<EventSchema, ATree> streamToATree = new HashMap<>();
    private final HashMap<String, HashSet<EventSchemaMatchMaker.PermuteAndProject>> streamToTags = new HashMap<>();
    private final HashMap<String, EPACallback> tagToEPA = new HashMap<>();
    private final HashMap<String, EventSchema> tagToSchema = new HashMap<>();

    public void addEPA(String tag, EPACallback callback) {
        tagToEPA.put(tag.toUpperCase(), callback);
    }

    public void registerATree(EventSchema eventSchema) {
        streamToATree.putIfAbsent(eventSchema, new ATree(eventSchema, new ATreeConfig(true, false, true, true, true)));
    }

    public void addPermuteAndProjects(List<EventSchemaMatchMaker.PermuteAndProject> permuteAndProjects) {
        for (EventSchemaMatchMaker.PermuteAndProject permuteAndProject : permuteAndProjects) {
            streamToTags.putIfAbsent(permuteAndProject.getStream(), new HashSet<>());
            streamToTags.get(permuteAndProject.getStream()).add(permuteAndProject);
        }
    }

    public EventSchema getEventSchemaOfTag(String tag){
        return tagToSchema.get(tag);
    }

    public void addExpression(String tag, EventSchema eventSchema, Expression expression) {
        String tagU = tag.toUpperCase();
        streamToATree.get(eventSchema).insert(expression, tagU);
        tagToSchema.put(tagU, eventSchema);
    }

    public void removeStream(String streamName) {
        streamToTags.remove(streamName.toUpperCase());
    }

    public void removeTag(String tag) {
        String tagU = tag.toUpperCase();
        tagToEPA.remove(tagU);
        EventSchema eventSchema = tagToSchema.remove(tagU);
        for (HashSet<EventSchemaMatchMaker.PermuteAndProject> permuteAndProjects : streamToTags.values()) {
            permuteAndProjects.removeIf(p -> p.getStream().equals(tagU));
        }
        if (eventSchema != null) {
            ATree aTree = streamToATree.get(eventSchema);
            if (aTree != null) aTree.delete(tagU);
        }
    }

    // ---- query-index effectiveness counters -----------------------------------------------------
    // Cumulative, O(1)-per-event bookkeeping (single writer: the engine thread; volatile so a GUI
    // sampler can read them every couple of seconds). {@code evaluatedCum} = the queries the ATree
    // actually selected (dispatched) across all events; {@code consideredCum} = the brute-force
    // baseline (every registered query, once per event). Their difference is how many query
    // evaluations the index let us skip. Nothing here is per-event I/O — throughput is unaffected.
    private volatile long evaluatedCum  = 0;
    private volatile long consideredCum = 0;

    public void match(String streamName, SystemTimeEvent event) {
        Set<EventSchemaMatchMaker.PermuteAndProject> permuteAndProjects =
                streamToTags.getOrDefault(streamName.toUpperCase(), new HashSet<>());
        long dispatched = 0;
        for (EventSchemaMatchMaker.PermuteAndProject permuteAndProject : permuteAndProjects) {
            EventSchema eventSchema = permuteAndProject.getEventSchema();
            SystemTimeEvent translatedEvent = permuteAndProject.permuteAndProject(event);
            Iterator<String> it = streamToATree.get(eventSchema).matchFast(translatedEvent);
            while (it.hasNext()) {
                tagToEPA.get(it.next()).receive(translatedEvent);
                dispatched++;
            }
        }
        evaluatedCum  += dispatched;
        consideredCum += tagToEPA.size(); // brute force would test the event against every query
    }

    /** Queries the index actually selected (dispatched) across all events so far. */
    public long getEvaluatedCumulative()  { return evaluatedCum; }
    /** Brute-force baseline: registered queries summed over every event so far. */
    public long getConsideredCumulative() { return consideredCum; }

    public ATree getATreeOfStream(String stream) {
        return streamToATree.get(stream);
    }
}

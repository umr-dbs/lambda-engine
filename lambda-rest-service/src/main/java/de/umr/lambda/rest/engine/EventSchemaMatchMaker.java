package de.umr.lambda.rest.engine;

import de.umr.event.Event;
import de.umr.event.impl.SystemTimeEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import lombok.Getter;

import java.util.*;

public class EventSchemaMatchMaker {
    private final HashMap<String, EventSchema> streamToSchemas = new HashMap<>();
    private final HashMap<String, EventSchema> tagsToSchemas = new HashMap<>();


    /**
     * Removes a stream from the matchmaker so it is no longer considered in future matches.
     */
    public void removeStream(String stream) {
        streamToSchemas.remove(stream.toUpperCase());
    }

    /**
     * Removes a tag from the matchmaker so it is no longer considered in future matches.
     */
    public void removeTag(String tag) {
        tagsToSchemas.remove(tag.toUpperCase());
    }

    /**
     * Registers a stream and immediately matches it against all already-known tag schemas.
     * Returns one {@link PermuteAndProject} for every tag whose schema is fully satisfied
     * by the new stream's schema.
     */
    public List<PermuteAndProject> addStreamAndMatch(String stream, EventSchema streamSchema) {
        streamToSchemas.put(stream.toUpperCase(), streamSchema);
        List<PermuteAndProject> result = new ArrayList<>();
        for (Map.Entry<String, EventSchema> entry : tagsToSchemas.entrySet()) {
            buildPermuteAndProject(stream.toUpperCase(), streamSchema, entry.getKey(), entry.getValue())
                    .ifPresent(result::add);
        }
        return result;
    }

    /**
     * Registers a tag (query output schema) and immediately matches it against all
     * already-known stream schemas.  Returns one {@link PermuteAndProject} for every
     * stream whose schema fully satisfies the tag schema.
     */
    public List<PermuteAndProject> addTagAndMatch(String tag, EventSchema tagSchema) {
        tagsToSchemas.put(tag.toUpperCase(), tagSchema);
        List<PermuteAndProject> result = new ArrayList<>();
        for (Map.Entry<String, EventSchema> entry : streamToSchemas.entrySet()) {
            buildPermuteAndProject(entry.getKey(), entry.getValue(), tag.toUpperCase(), tagSchema)
                    .ifPresent(result::add);
        }
        return result;
    }

    /** Returns the names of all tags that the given stream contributes to. */
    public List<String> getContributingTags(String stream) {
        EventSchema streamSchema = streamToSchemas.get(stream.toUpperCase());
        if (streamSchema == null) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, EventSchema> entry : tagsToSchemas.entrySet()) {
            if (buildPermuteAndProject(stream.toUpperCase(), streamSchema, entry.getKey(), entry.getValue()).isPresent())
                result.add(entry.getKey());
        }
        return result;
    }

    /** Returns the names of all streams that contribute to the given tag. */
    public List<String> getContributingStreams(String tag) {
        EventSchema tagSchema = tagsToSchemas.get(tag.toUpperCase());
        if (tagSchema == null) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, EventSchema> entry : streamToSchemas.entrySet()) {
            if (buildPermuteAndProject(entry.getKey(), entry.getValue(), tag.toUpperCase(), tagSchema).isPresent())
                result.add(entry.getKey());
        }
        return result;
    }

    /**
     * Matches the given target schema against all registered streams.
     * For every stream whose schema contains all attributes of {@code eventSchema}
     * a {@link PermuteAndProject} is returned.
     */
    public List<PermuteAndProject> matchSchema(EventSchema eventSchema) {
        List<PermuteAndProject> result = new ArrayList<>();
        for (Map.Entry<String, EventSchema> entry : streamToSchemas.entrySet()) {
            buildPermuteAndProject(entry.getKey(), entry.getValue(), entry.getKey(), eventSchema)
                    .ifPresent(result::add);
        }
        return result;
    }

    public PermuteAndProject extractPermuteAndProject(EventSchema sourceSchema, EventSchema targetSchema){
        return buildPermuteAndProject("", sourceSchema, "", targetSchema).get();
    }

    /**
     * Tries to build a {@link PermuteAndProject} that maps {@code streamSchema} onto
     * {@code targetSchema}.  Returns empty if the stream does not contain every attribute
     * required by the target.
     *
     * @param streamName   name stored in the resulting {@link PermuteAndProject}
     * @param streamSchema candidate schema (must contain all target attributes)
     * @param tagName      unused for the mapping itself, kept for symmetry / future use
     * @param targetSchema the required attribute set (name + type must match)
     */
    private Optional<PermuteAndProject> buildPermuteAndProject(
            String streamName, EventSchema streamSchema,
            String tagName,    EventSchema targetSchema) {

        int targetSize    = targetSchema.getNumAttributes();
        int candidateSize = streamSchema.getNumAttributes();
        int[] projectionIndices = new int[targetSize];

        for (int i = 0; i < targetSize; i++) {
            Attribute target = targetSchema.getAttribute(i);
            int idx = -1;
            for (int k = 0; k < candidateSize; k++) {
                Attribute candidate = streamSchema.getAttribute(k);
                if (candidate.getName().equals(target.getName())
                        && candidate.getType().equals(target.getType())) {
                    idx = k;
                    break;          // stop at the first match — attribute names are unique per schema
                }
            }
            if (idx < 0) return Optional.empty();
            projectionIndices[i] = idx;
        }

        return Optional.of(new PermuteAndProject(streamName, projectionIndices, targetSchema));
    }

    public static class PermuteAndProject {
        @Getter
        public final String stream;
        public final int[] projectionIndices;
        @Getter
        public final EventSchema eventSchema;

        public PermuteAndProject(String stream, int[] projectionIndices, EventSchema eventSchema) {
            this.stream = stream;
            this.projectionIndices = projectionIndices;
            this.eventSchema = eventSchema;
        }

        public SystemTimeEvent permuteAndProject(Event systemTimeEvent){
            Object[] payload = new Object[projectionIndices.length];
            for(int i = 0; i < projectionIndices.length; i++){
                payload[i] = systemTimeEvent.get(projectionIndices[i]);
            }
            return new SystemTimeEvent(
                    payload,
                    systemTimeEvent.getT1(),
                    systemTimeEvent.getT2(),
                    systemTimeEvent.getStartingSystemTime(),
                    systemTimeEvent.getEndingSystemTime());
        }
        @Override
        public int hashCode(){
            return this.eventSchema.hashCode() + stream.hashCode();
        }

        @Override
        public boolean equals(Object other){
            if(other==this)
                return true;
            if(!(other instanceof PermuteAndProject))
                return false;
            PermuteAndProject o = (PermuteAndProject) other;
            return o.getStream().compareTo(this.getStream())==0&&eventSchema.equals(o.getEventSchema());
        }
    }


}

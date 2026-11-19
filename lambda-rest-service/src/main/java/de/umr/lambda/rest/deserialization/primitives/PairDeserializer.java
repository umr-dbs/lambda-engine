package de.umr.lambda.rest.deserialization.primitives;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.deser.ContextualDeserializer;
import de.umr.jepc.v2.api.util.Pair;
import org.springframework.boot.jackson.JsonComponent;

import java.io.IOException;

@JsonComponent
public class PairDeserializer extends JsonDeserializer<Pair<?,?>> implements ContextualDeserializer {
    private JavaType valueType_1;
    private JavaType valueType_2;

    @Override
    public JsonDeserializer<?> createContextual(DeserializationContext ctxt, BeanProperty property) {
        if (property == null) {
            this.valueType_1 = ctxt.getContextualType().containedType(0);
            this.valueType_2 = ctxt.getContextualType().containedType(1);
        }
        else {
            this.valueType_1 = property.getType().containedType(0);
            this.valueType_2 = property.getType().containedType(1);
        }
        return this;
    }

    @Override
    public Pair<?,?> deserialize(JsonParser parser, DeserializationContext ctxt) throws IOException {
        JsonNode node = parser.getCodec().readTree(parser);
        return new Pair<>(
                node.get("_1").traverse(parser.getCodec()).readValueAs(valueType_1.getRawClass()),
                node.get("_2").traverse(parser.getCodec()).readValueAs(valueType_2.getRawClass()));
    }
}
package de.umr.lambda.rest.deserialization.primitives;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidDefinitionException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.module.SimpleModule;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.jepc.v2.api.util.Pair;
import de.umr.lambda.rest.deserialization.EventSchemaDeserializer;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;

public class PairDeserializerTest {

    @Test
    public void testDeserializePair() throws IOException {
        var input = "{\"_1\":13, \"_2\":3.7}";
        var expectedOutput = new Pair<>(13L,3.7);

        var module = new SimpleModule().addDeserializer(Pair.class, new PairDeserializer());
        var objectMapper = new ObjectMapper().registerModule(module);

        var output = objectMapper.readValue(input, new TypeReference<Pair<Long,Double>>() {});

        Assert.assertEquals(output,expectedOutput);
    }

    @Test
    public void testDeserializePairCustomValueType() throws IOException {
        var input = "{\"_1\":{\"name\":\"TESTATTRIBUTE\",\"type\":\"LONG\",\"properties\":{}}," +
                "\"_2\":[{\"name\":\"SCHEMAATTRIBUTE1\",\"type\":\"DOUBLE\",\"properties\":{}}," +
                "{\"name\":\"SCHEMAATTRIBUTE2\",\"type\":\"STRING\",\"properties\":{}}]}";
        var expectedOutput = new Pair<>(
                new Attribute("testAttribute", Attribute.DataType.LONG),
                new EventSchema(
                        new Attribute("schemaAttribute1", Attribute.DataType.DOUBLE),
                        new Attribute("schemaAttribute2", Attribute.DataType.STRING)));


        var module = new SimpleModule();
        module.addDeserializer(Pair.class, new PairDeserializer());
        module.addDeserializer(Attribute.class, new AttributeDeserializer());
        module.addDeserializer(EventSchema.class, new EventSchemaDeserializer());
        var objectMapper = new ObjectMapper().registerModule(module);

        var output = objectMapper.readValue(input, new TypeReference<Pair<Attribute,EventSchema>>() {});

        Assert.assertEquals(output,expectedOutput);
    }

    @Test
    public void testDeserializePairUnknownCustomValueType() {
        var input = "{\"_1\":{\"name\":\"TESTATTRIBUTE1\",\"type\":\"LONG\",\"properties\":{}}," +
                "\"_2\":[{\"name\":\"TESTATTRIBUTE2\",\"type\":\"DOUBLE\",\"properties\":{}}]}";

        var module = new SimpleModule();
        module.addDeserializer(Pair.class, new PairDeserializer());
        var objectMapper = new ObjectMapper().registerModule(module);

        Assert.assertThrows(InvalidDefinitionException.class,
                () -> objectMapper.readValue(input, new TypeReference<Pair<Attribute,Attribute>>() {}));
    }

    @Test
    public void testDeserializePairMalformedFieldName() {
        var input = "{\"x\":13, \"y\":3.7}";

        var module = new SimpleModule();
        module.addDeserializer(Pair.class, new PairDeserializer());
        var objectMapper = new ObjectMapper().registerModule(module);

        Assert.assertThrows(NullPointerException.class,
                () -> objectMapper.readValue(input, new TypeReference<Pair<Long,Double>>() {}));
    }

    @Test
    public void testDeserializePairInvalidValueType() {
        var input = "{\"_1\":\"thirteen\", \"_2\":3.7}";

        var module = new SimpleModule();
        module.addDeserializer(Pair.class, new PairDeserializer());
        var objectMapper = new ObjectMapper().registerModule(module);

        Assert.assertThrows(InvalidFormatException.class,
                () -> objectMapper.readValue(input, new TypeReference<Pair<Long,Double>>() {}));
    }
}

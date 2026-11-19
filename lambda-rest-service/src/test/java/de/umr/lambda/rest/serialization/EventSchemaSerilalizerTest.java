package de.umr.lambda.rest.serialization;

import java.io.IOException;

import org.junit.Assert;
import org.junit.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.Attribute.DataType;
import de.umr.event.schema.EventSchema;
import de.umr.lambda.rest.deserialization.EventSchemaDeserializer;


/**
 * 
 */
public class EventSchemaSerilalizerTest {

	@Test
	public void testSerialize() throws IOException {
		EventSchema schema = new EventSchema(
				new Attribute("A1", DataType.BYTE),
				new Attribute("A2", DataType.SHORT),
				new Attribute("A3", DataType.INTEGER),
				new Attribute("A4", DataType.LONG),
				new Attribute("A5", DataType.FLOAT),
				new Attribute("A6", DataType.DOUBLE),
				new Attribute("A7", DataType.STRING),
				new Attribute("A8", DataType.GEOMETRY)
			);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(EventSchema.class, new EventSchemaSerializer());
		module.addDeserializer(EventSchema.class, new EventSchemaDeserializer());
		mapper.registerModule(module);
		String result = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(schema);

		EventSchema des = mapper.readerFor(EventSchema.class).readValue(result);
		
		Assert.assertEquals(schema, des);
	}

}

package de.umr.lambda.rest.serialization.primitives;

import java.io.IOException;

import org.junit.Assert;
import org.junit.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.Attribute.DataType;
import de.umr.lambda.rest.deserialization.primitives.AttributeDeserializer;


/**
 * 
 */
public class AttributeSerializerTest {

	/**
	 * Test method for {@link de.umr.lambda.rest.serialization.primitives.AttributeSerializer#serialize(de.umr.event.schema.Attribute, com.fasterxml.jackson.core.JsonGenerator, com.fasterxml.jackson.databind.SerializerProvider)}.
	 * @throws IOException 
	 */
	@Test
	public void testSerializeOK() throws IOException {
		Attribute attrib = new Attribute("A1", DataType.GEOMETRY);
		attrib.setNullable(true);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Attribute.class, new AttributeSerializer());
		module.addDeserializer(Attribute.class, new AttributeDeserializer());
		mapper.registerModule(module);
		String result = mapper.writer().writeValueAsString(attrib);
		System.out.println(result);
		Attribute des = mapper.readerFor(Attribute.class).readValue(result);
		Assert.assertEquals(attrib, des);
	}
}

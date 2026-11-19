package de.umr.lambda.rest.deserialization.primitives;

import java.io.IOException;

import org.junit.Assert;
import org.junit.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.Attribute.DataType;


/**
 * 
 */
public class AttributeDeserializerTest {

	@Test
	public void testDeserializeOK() throws IOException {
		
		String in = "{\"name\":\"A1\",\"type\":\"GEOMETRY\",\"properties\":{\"nullable\":\"true\"}}";
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Attribute.class, new AttributeDeserializer());
		mapper.registerModule(module);
		
		
		Attribute des = mapper.readerFor(Attribute.class).readValue(in);
		
		
		Attribute expected = new Attribute("A1", DataType.GEOMETRY);
		expected.setNullable(true);
		
		Assert.assertEquals(expected, des);
	}
	
	@Test
	public void testDeserializeNoPropertiesOK() throws IOException {
		
		String in = "{\"name\":\"A1\",\"type\":\"GEOMETRY\"}";
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Attribute.class, new AttributeDeserializer());
		mapper.registerModule(module);
		
		Attribute des = mapper.readerFor(Attribute.class).readValue(in);
		
		
		Attribute expected = new Attribute("A1", DataType.GEOMETRY);
		
		Assert.assertEquals(expected, des);
	}
	
	@Test( expected = IllegalArgumentException.class )
	public void testDeserializeIllegalType() throws IOException {
		
		String in = "{\"name\":\"A1\",\"type\":\"POLYGON\"}";
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Attribute.class, new AttributeDeserializer());
		mapper.registerModule(module);
		
		Attribute des = mapper.readerFor(Attribute.class).readValue(in);
		
		
		Attribute expected = new Attribute("A1", DataType.GEOMETRY);
		
		Assert.assertEquals(expected, des);
	}

}

package de.umr.lambda.rest.deserialization.event;

import java.io.IOException;

import org.junit.Assert;
import org.junit.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;

import de.umr.event.Event;
import de.umr.event.impl.SimpleEvent;
import de.umr.event.schema.Attribute;
import de.umr.event.schema.Attribute.DataType;
import de.umr.event.schema.EventSchema;


/**
 * 
 */
public class EventDeserializerTest {
	
	private final EventSchema schema = new EventSchema(
			new Attribute("A0", DataType.BOOLEAN),
			new Attribute("A1", DataType.BYTE),
			new Attribute("A2", DataType.SHORT),
			new Attribute("A3", DataType.INTEGER),
			new Attribute("A4", DataType.LONG),
			new Attribute("A5", DataType.FLOAT),
			new Attribute("A6", DataType.DOUBLE),
			new Attribute("A7", DataType.STRING),
			new Attribute("A8", DataType.GEOMETRY)
		);

	@Test
	public void testOK() throws IOException {
		
		String json = "{\"A0\":true,\"A1\":1,\"A2\":2,\"A3\":3,\"A4\":4,\"A5\":5.0,\"A6\":6.0,\"A7\":\"7\",\"A8\":{\"type\":\"Point\",\"coordinates\":[8.0,8.0]},\"tstart\":42,\"tend\":1337}";
		
		Object[] payload = {
				true,
				(byte) 1,
				(short) 2,
				3,
				4L,
				5f,
				6d,
				"7",
				new GeometryFactory().createPoint(new Coordinate(8.0, 8.0))
			};
		
		Event expected = new SimpleEvent(payload, 42,1337);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);

		Event des = mapper.readerFor(Event.class).readValue(json);
		Assert.assertEquals(expected, des);
	}
	
	@Test
	public void testCaseInsensitiveOK() throws IOException {
		
		String json = "{\"a0\":true,\"a1\":1,\"A2\":2,\"A3\":3,\"A4\":4,\"A5\":5.0,\"A6\":6.0,\"A7\":\"7\",\"A8\":{\"type\":\"Point\",\"coordinates\":[8.0,8.0]},\"TSTART\":42,\"TEnd\":1337}";
		
		Object[] payload = {
				true,
				(byte) 1,
				(short) 2,
				3,
				4L,
				5f,
				6d,
				"7",
				new GeometryFactory().createPoint(new Coordinate(8.0, 8.0))
			};
		
		Event expected = new SimpleEvent(payload, 42,1337);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);

		Event des = mapper.readerFor(Event.class).readValue(json);
		Assert.assertEquals(expected, des);
	}
	
	@Test
	public void testNullValuesOK() throws IOException {
		
		String json = "{\"A0\":null,\"A1\":null,\"A2\":null,\"A3\":null,\"A4\":null,\"A5\":null,\"A6\":null,\"A7\":null,\"A8\":null,\"tstart\":42,\"tend\":1337}";
		
		Object[] payload = new Object[9];
		Event expected = new SimpleEvent(payload, 42,1337);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);

		Event des = mapper.readerFor(Event.class).readValue(json);
		Assert.assertEquals(expected, des);
	}
	
	@Test
	public void testMissingValuesOK() throws IOException {
		
		String json = "{\"tstart\":42,\"tend\":1337}";
		
		Object[] payload = new Object[9];
		Event expected = new SimpleEvent(payload, 42,1337);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);

		Event des = mapper.readerFor(Event.class).readValue(json);
		Assert.assertEquals(expected, des);
	}
	
	@Test
	public void testMissingEndTimestampOK() throws IOException {
		
		String json = "{\"tstart\":42}";
		
		Object[] payload = new Object[9];
		Event expected = new SimpleEvent(payload, 42);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);

		Event des = mapper.readerFor(Event.class).readValue(json);
		Assert.assertEquals(expected, des);
	}
	
	@Test(expected = IllegalArgumentException.class)
	public void testMissingStartTimestampFail() throws IOException {
		String json = "{}";
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);
		mapper.readerFor(Event.class).readValue(json);
	}

}

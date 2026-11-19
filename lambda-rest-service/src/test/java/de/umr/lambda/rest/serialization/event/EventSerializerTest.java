package de.umr.lambda.rest.serialization.event;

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
import de.umr.lambda.rest.deserialization.event.EventDeserializer;


/**
 * 
 */
public class EventSerializerTest {
	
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
		
		Event in = new SimpleEvent(payload, 42,1337);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Event.class, new EventSerializer(schema));
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);
		String result = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(in);

		Event des = mapper.readerFor(Event.class).readValue(result);

		Assert.assertEquals(in, des);
	}
	
	@Test
	public void testNullValuesOK() throws IOException {
		Object[] payload = new Object[9];
		
		Event in = new SimpleEvent(payload, 42,1337);
		
		ObjectMapper mapper = new ObjectMapper();
		SimpleModule module = new SimpleModule();
		module.addSerializer(Event.class, new EventSerializer(schema));
		module.addDeserializer(Event.class, new EventDeserializer(schema));
		mapper.registerModule(module);
		String result = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(in);

		Event des = mapper.readerFor(Event.class).readValue(result);

		Assert.assertEquals(in, des);
	}

}

package de.umr.lambda.ql.lang;

import org.junit.Test;

import de.umr.event.schema.Attribute;
import de.umr.event.schema.EventSchema;
import de.umr.event.schema.SchemaProvider;
import de.umr.lambda.ql.util.SingletonSchemaProvider;

public class EPQueryCompilerTest {
	
	private static final EventSchema FLIGHTS_SCHEMA = new EventSchema(
	        new Attribute("time", Attribute.DataType.LONG),
	        new Attribute("icao24", Attribute.DataType.STRING),
	        new Attribute("pos", Attribute.DataType.GEOMETRY).setProperty("index", "true"),
	        new Attribute("velocity", Attribute.DataType.DOUBLE),
	        new Attribute("heading", Attribute.DataType.DOUBLE),
	        new Attribute("vertrate", Attribute.DataType.DOUBLE),
	        new Attribute("callsign", Attribute.DataType.STRING),
	        new Attribute("onground", Attribute.DataType.STRING),
	        new Attribute("alert", Attribute.DataType.STRING),
	        new Attribute("spi", Attribute.DataType.STRING),
	        new Attribute("squawk", Attribute.DataType.INTEGER),
	        new Attribute("baroaltitude", Attribute.DataType.DOUBLE),
	        new Attribute("geoaltitude", Attribute.DataType.DOUBLE),
	        new Attribute("lastposupdate", Attribute.DataType.DOUBLE),
	        new Attribute("lastcontact", Attribute.DataType.DOUBLE) 
	    );
		
	private static final SchemaProvider FLIGHTS_PROVIDER = new SingletonSchemaProvider("FLIGHTS", FLIGHTS_SCHEMA);

	@Test(expected = QueryParseException.class)
	public void testCompileInvalidClauseOrder() {
		String query = "SELECT \n" + 
				"    MIN(time) AS ts \n" + 
				"  FROM FLIGHTS \n" +
				"  HAVING TE > 10\n" +
				"  WINDOW(COUNT 175 EVENTS JUMP 1 EVENT)";
		
		EPQueryCompiler.compileQuery(query, FLIGHTS_PROVIDER);
	}
	
	@Test(expected = QueryParseException.class)
	public void testCompileInvalidClauseOrder2() {
		String query = "SELECT \n" + 
				"    MIN(time) AS ts \n" + 
				"  FROM FLIGHTS \n" +
				"  WINDOW(COUNT 175 EVENTS JUMP 1 EVENT) \n" +
				"  WHERE TIME > 10";
		
		EPQueryCompiler.compileQuery(query, FLIGHTS_PROVIDER);
	}
	
	@Test
	public void testCompileSemicolon() {
		String query = "SELECT \n" + 
				"    MIN(time) AS ts \n" + 
				"  FROM FLIGHTS \n" +
				"  WINDOW(COUNT 175 EVENTS JUMP 1 EVENT);";
		
		EPQueryCompiler.compileQuery(query, FLIGHTS_PROVIDER);
	}

}

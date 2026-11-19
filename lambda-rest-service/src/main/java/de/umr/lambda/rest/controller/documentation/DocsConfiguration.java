package de.umr.lambda.rest.controller.documentation;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.models.media.*;
import org.springdoc.core.customizers.OpenApiCustomiser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

@Configuration
@OpenAPIDefinition
public class DocsConfiguration {

    private final String streamName = "TestStream";

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    private @interface InitializeSchema{
    }

    @Bean
    public OpenApiCustomiser openApiCustomiser() {
        return openApi -> {
            var schemas = openApi.getComponents().getSchemas();
            for(Method method : DocsConfiguration.class.getDeclaredMethods()){
                if(Arrays.stream(method.getDeclaredAnnotations()).noneMatch(x->x.annotationType() == InitializeSchema.class))
                    continue;
                try {
                    Object obj = method.invoke(this);
                    Schema<?> schema = (Schema<?>) obj;
                    schemas.put(schema.getName(), schema);
                } catch (IllegalAccessException | InvocationTargetException e) {
                    throw new RuntimeException(e);
                }
            }
        };
    }

    @InitializeSchema
    private Schema<?> createBuildVersionSchema(){
        return new ObjectSchema()
                .name("BuildVersionSchema")
                .title("Info about the version of the Lambda Engine")
                .addProperty("buildVersion", new StringSchema().example("0.1.0"))
                .addProperty("commitId", new StringSchema().example("75927ecee5843e4f73d0ebe2f9e48a05652a3136"))
                .addProperty("branch", new StringSchema().example("main"));
    }

    /**
     * Dummy response schema for /streams/{streamName}/info (GET)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createStreamInfoResponseSchema(){
        //Create time interval schema
        var timeIntervalSchema = new ObjectSchema()
                .addProperty("lower", new IntegerSchema().example("10"))
                .addProperty("upper", new IntegerSchema().example("100"))
                .addProperty("lowerInclusive", new BooleanSchema().example(true))
                .addProperty("upperInclusive", new BooleanSchema().example(true));

        //Create Stream info schema
        return new ObjectSchema()
                .name("DummyStreamInfoSchema")
                .title("Stream info response schema")
                .addProperty("name", new StringSchema().example(streamName))
                .addProperty("eventCount", new IntegerSchema().example(1))
                .addProperty("timeInterval", timeIntervalSchema)
                .addProperty("schema", new ArraySchema().items(createAttributeSchema()));
    }

    /**
     * Dummy response schema for /streams (GET)
     *
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createStreamsResponseSchema(){
        //Create List of Strings
        return new ArraySchema()
                .name("DummyGetStreamResponseSchema")
                .title("Stream response schema")
                .items(new StringSchema().example(streamName));
    }

    /**
     * Dummy schema for CreateStreamRequest /streams (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createCreateStreamRequestSchema(){
        //Attribute
        Schema<?> attributeSchema = createAttributeSchema();
        attributeSchema.getProperties()
                .get("properties")
                .addProperty("index", new StringSchema().example("true"));
        //Create CreateStreamRequest schema
        return new ObjectSchema()
                .name("DummyCreateStreamRequest")
                .title("Create stream schema")
                .addProperty("name", new StringSchema().example(streamName))
                .addProperty("schema", new ArraySchema()
                        .items(attributeSchema));
    }

    /**
     * Dummy schema for StreamSchema /streams/{streamName} (GET)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createStreamSchemaSchema(){
        //Create properties for Attribute
        Schema<?> schema = new ArraySchema().name("Stream schema request schema");
        schema.items(createAttributeSchema()).name("DummyStreamSchemaSchema");
        return schema;
    }

    /**
     * Dummy schema for ChronicleDBInsertRequest /insert (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createChronicleDBInsertRequestSchema(){
        var newInsertEventSchema = new ObjectSchema()
                .addProperty("Attribute1", new IntegerSchema().example(77))
                .addProperty("tstart", new IntegerSchema().example(10))
                .addProperty("tend", new IntegerSchema().example(11));

        return new ObjectSchema()
                .name("DummyChronicleDBInsertRequestSchema")
                .title("ChronicleDB Insert request schema")
                .addProperty("name", new StringSchema().example(streamName))
                .addProperty("events", new ArraySchema().items(newInsertEventSchema));

    }

    /**
     * Dummy schema for SchemaRequest /queries/schema (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createSchemaRequestSchema(){
        return new ObjectSchema()
                .name("DummySchemaRequestSchema")
                .title("Query schema request schema")
                .addProperty("query", new StringSchema().example("SELECT * FROM " + streamName));
    }

    /**
     * Dummy schema for QueryRequest /queries (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createQueryRequestSchema(){
        return new ObjectSchema()
                .name("DummyQueryRequestSchema")
                .title("ChronicleDB Query schema request schema")
                .addProperty("query", new StringSchema().example("SELECT * FROM " + streamName))
                .addProperty("startTime", new IntegerSchema().example(9))
                .addProperty("endTime", new IntegerSchema().example(12));
    }

    /**
     * Dummy schema for ChronicleDBQueryResponse /queries (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createChronicleDBQueryResponseSchema(){
        var resultEventSchema = new ObjectSchema()
                .addProperty("Attribute1", new IntegerSchema().example(77))
                .addProperty("tstart", new IntegerSchema().example(10))
                .addProperty("tend", new IntegerSchema().example(11));

        return new ArraySchema()
                .title("ChronicleDB query response schema")
                .name("DummyChronicleDBQueryResponseSchema")
                .items(resultEventSchema);
    }

    /**
     * Dummy schema for RegisteredQueryRequest /queries/registered/{queryName} (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createRegisteredQueryRequestSchema(){
        return new ObjectSchema()
                .name("DummyRegisteredQueryRequestSchema")
                .title("ChronicleDB Registered query request schema")
                .addProperty("startTime", new IntegerSchema().example(5))
                .addProperty("endTime", new IntegerSchema().example(15));
    }

    /**
     * Dummy schema for QueryRegistrationRequest /queries/registered (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createQueryRegistrationRequestSchema(){
        return new ObjectSchema()
                .name("DummyQueryRegistrationRequestSchema")
                .title("ChronicleDB query registration request schema")
                .addProperty("queryId", new StringSchema().example("TestQueryId"))
                .addProperty("query", new StringSchema().example("SELECT * FROM " + streamName));
    }

    /**
     * Dummy schema for Response of /queries/registered (GET)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createResponseRegisteredQueriesSchema(){
        return new ObjectSchema()
                .name("DummyResponseRegisteredQueriesSchema")
                .title("Registered queries response schema")
                .addProperty("TestQueryId", new StringSchema().example("SELECT * FROM " + streamName));
    }

    /**
     * Dummy schema for jepc insert request /jepc/insert (POST)
     * Currently same as ChronicleDBInsertRequest!
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createJEPCInsertRequestSchema(){
        return createChronicleDBInsertRequestSchema().name("DummyJEPCInsertRequestSchema").title("JEPC insert request schema");
    }

    /**
     * Dummy schema for jepc query request /jepc/queries (POST)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createJEPCCreateQueryRequestSchema(){
        return new ObjectSchema()
                .name("DummyJEPCCreateQueryRequestSchema")
                .title("JEPC create query request schema")
                .addProperty("name", new StringSchema().example("TestQuery"))
                .addProperty("query", new StringSchema().example("SELECT * FROM " + streamName));
    }

    /**
     * Dummy schema for jepc query response
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createJEPCQueryResponse(){
        return createChronicleDBQueryResponseSchema().name("DummyJEPCQueryResponseSchema").title("JEPC query response schema");
    }

    /**
     * Example which is used in for QuerySubscribeRequest (/jepc/{queryName}/subscribe) as well as for
     * JEPCSubscribeInfo (/jepc/queries/{queryName}/subscribe (GET))
     * @return the schema representing both classes.
     */
    private Schema<?> createExampleQuerySubscribeRequest(){
        return new ObjectSchema()
                .addProperty("url", new StringSchema().example("dummyUrl"))
                .addProperty("batchSink", new BooleanSchema().example(true))
                .addProperty("granularity", new IntegerSchema().example(4));
    }

    /**
     * Dummy schema for query subscribe request /jepc/{queryName}/subscribe
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createQuerySubscribeRequestSchema(){
        return createExampleQuerySubscribeRequest()
                .name("DummyQuerySubscribeRequest")
                .title("JEPC query subscribe request schema");

    }

    /**
     * Dummy response schema for /jepc/queries/{queryName}/subscribe (GET)
     * @return the dummy schema
     */
    @InitializeSchema
    private Schema<?> createAllSubscriberResponse(){
        return new ArraySchema()
                .name("DummyAllSubscriberResponse")
                .title("All subscriber response schema")
                .items(createExampleQuerySubscribeRequest().addProperty("queryName",
                        new StringSchema().example("TestQuery")));
    }

    private Schema<?> createAttributeSchema(){
        return new ObjectSchema()
                .addProperty("name", new StringSchema().example("Attribute1"))
                .addProperty("type", new StringSchema().example("DOUBLE"))
                .addProperty("properties", new ObjectSchema()
                        .addProperty("nullable", new StringSchema().example("false")));
    }
}

package de.umr.lambda.webdemo;

import de.umr.chronicledb.io.util.IOUtil;
import de.umr.lambda.rest.controller.QueueTransactionController;
import de.umr.lambda.rest.deserialization.EventSchemaDeserializer;
import de.umr.lambda.rest.engine.ChronicleEngine;
import de.umr.lambda.rest.engine.JEPCEngine;
import de.umr.lambda.rest.engine.QueueBasedTransactionalEngine;
import de.umr.lambda.rest.serialization.EventSchemaSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Wires the console onto the real service.
 *
 * <p>The engine is built here as a bean so that two things share one instance: the console's own
 * endpoints under {@code /api}, and {@link QueueTransactionController}, which this configuration
 * imports so the full {@code /queue} API is served by this application. Everything the console
 * does to the engine — registering streams, subscribing, pushing events, querying, verifying —
 * goes through that controller, exactly as any other client would.
 *
 * <p>The component scan pulls in the {@code @JsonComponent} serializers and deserializers the
 * controller needs to read schemas and events and to write query and verify answers.
 */
@Configuration
@Import(QueueTransactionController.class)
@ComponentScan(basePackageClasses = {EventSchemaSerializer.class, EventSchemaDeserializer.class})
public class WebDemoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(WebDemoConfiguration.class);

    /** destroyMethod="" on purpose: the transactional engine closes both stores itself. */
    @Bean(destroyMethod = "")
    public ChronicleEngine chronicleEngine(@Value("${demo.directory:./webDemoData}") String directory,
                                           @Value("${demo.fresh:true}") boolean fresh) throws Exception {
        Path root = Paths.get(directory);
        if (fresh) {
            IOUtil.deleteDirectoryRecursively(root);
            log.info("Started from an empty directory '{}'.", root.toAbsolutePath());
        }
        return new ChronicleEngine(root.resolve("chronicle"));
    }

    @Bean(destroyMethod = "")
    public JEPCEngine jepcEngine(@Value("${demo.directory:./webDemoData}") String directory) throws Exception {
        return new JEPCEngine(Paths.get(directory).resolve("jepc"));
    }

    @Bean(destroyMethod = "close")
    public QueueBasedTransactionalEngine queueBasedTransactionalEngine(
            @Value("${demo.directory:./webDemoData}") String directory,
            ChronicleEngine chronicleEngine, JEPCEngine jepcEngine) throws Exception {
        return new QueueBasedTransactionalEngine(
                Paths.get(directory).resolve("transaction").toString(), chronicleEngine, jepcEngine);
    }

    @Bean(destroyMethod = "close")
    public WebDemoEngine webDemoEngine(@Value("${demo.directory:./webDemoData}") String directory,
                                       @Value("${demo.cards:25}") int cards,
                                       @Value("${demo.loadSample:true}") boolean loadSample,
                                       @Value("${server.port:8090}") int port,
                                       ChronicleEngine chronicleEngine,
                                       JEPCEngine jepcEngine,
                                       QueueBasedTransactionalEngine engine) throws Exception {
        return new WebDemoEngine(directory, cards, loadSample, port,
                chronicleEngine, jepcEngine, engine);
    }
}

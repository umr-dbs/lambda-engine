package de.umr.lambda.rest;

import de.umr.chronicledb.common.query.cursor.Cursor;
import de.umr.event.Event;
import de.umr.event.ex.EPException;
import de.umr.lambda.rest.engine.ChronicleEngine;
import de.umr.lambda.rest.engine.JEPCEngine;
import de.umr.lambda.rest.engine.SynchronousQueryHandler;
import de.umr.lambda.rest.engine.TransactionEngine;
import de.umr.lambda.rest.engine.query.QueryDescription;
import de.umr.lambda.rest.util.BuildVersion;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.info.GitProperties;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.nio.file.Paths;
import java.time.Duration;

@Configuration
public class LambdaRestAppConfiguration {

    @Value("${lambda.chronicledb.path}")
    private String chronicleDbPath;

    @Value("${lambda.jepc.path}")
    private String jepcPath;

    @Value("${lambda.transaction.path}")
    private String transactionPath;

    @Bean
    public BuildVersion buildVersion(GitProperties gitProperties) {
        return new BuildVersion(gitProperties.get("build.version"), gitProperties.getCommitId(), gitProperties.getBranch());
    }

    @Bean
    public ChronicleEngine database() {
    	try {
    		return new ChronicleEngine(Paths.get(chronicleDbPath));
    	} catch ( IOException ioex ) {
    		throw new RuntimeException("Could not initialize ChronicleEngine.", ioex);
    	}
    }

    @Bean
    public JEPCEngine jepcEngine() {
        try {
            return new JEPCEngine(Paths.get(jepcPath));
        } catch (IOException | EPException ex ) {
            throw new RuntimeException("Could not initialize JEPCEngine.", ex);
        }
    }

    @Bean
    public TransactionEngine transactionEngine(ChronicleEngine database, JEPCEngine jepcEngine) {
        try {
            return new TransactionEngine(transactionPath,database, jepcEngine);
        } catch (IOException ex) {
            throw new RuntimeException("Could not initialize TransactionEngine.", ex);
        }
    }

    @Bean
    public RestTemplate restTemplate(RestTemplateBuilder builder) {
        return builder
                .setConnectTimeout(Duration.ofMillis(3000))
                .setReadTimeout(Duration.ofMillis(3000))
                .build();
    }

    @Bean
    @ConditionalOnMissingBean
    public RequestHandler<QueryDescription, Cursor<Event>> requestHandler() {
        return new SynchronousQueryHandler(database());
    }

//    @Bean
//    public BatchedCursorCache cache(){
//        return new BatchedCursorCache();
//    }
}

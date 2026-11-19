package de.umr.lambda.rest;

import de.umr.lambda.rest.engine.ChronicleEngine;
import de.umr.lambda.rest.engine.JEPCEngine;
import de.umr.lambda.rest.engine.QueueBasedTransactionalEngine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

/**
 * Builds the {@link QueueBasedTransactionalEngine} behind
 * {@link de.umr.lambda.rest.controller.QueueTransactionController}, and only when that
 * controller is switched on:
 *
 * <pre>
 *   lambda.queue.transaction.controller.enabled=true
 *   lambda.queue.transaction.path=./data/queue-transaction   # optional
 * </pre>
 *
 * The engine shares the ChronicleEngine and JEPCEngine beans with the existing
 * {@link de.umr.lambda.rest.engine.TransactionEngine}, but keeps its own write-ahead log and
 * its own system time counter, which is why the path defaults to a directory of its own. Both
 * engines write to the same two stores, so run one controller at a time.
 */
@Configuration
@ConditionalOnProperty("lambda.queue.transaction.controller.enabled")
public class QueueEngineConfiguration {

    @Value("${lambda.queue.transaction.path:${lambda.transaction.path}-queue}")
    private String queueTransactionPath;

    @Bean(destroyMethod = "close")
    public QueueBasedTransactionalEngine queueBasedTransactionalEngine(
            ChronicleEngine database, JEPCEngine jepcEngine) {
        try {
            return new QueueBasedTransactionalEngine(queueTransactionPath, database, jepcEngine);
        } catch (IOException ex) {
            throw new RuntimeException("Could not initialize QueueBasedTransactionalEngine.", ex);
        }
    }
}

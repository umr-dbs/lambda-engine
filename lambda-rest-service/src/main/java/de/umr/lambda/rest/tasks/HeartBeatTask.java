package de.umr.lambda.rest.tasks;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty("lambda.heartbeat.enabled")
public class HeartBeatTask {

    private static final Logger logger = LoggerFactory.getLogger(HeartBeatTask.class);

    @Scheduled(fixedRateString = "${lambda.heartbeat.rate}")
    public void heartBeat() {
        logger.info("Rest service still alive");
    }
}

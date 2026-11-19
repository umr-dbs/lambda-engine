package de.umr.lambda.rest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.info.GitProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import javax.annotation.PostConstruct;

@SpringBootApplication
@EnableScheduling
public class LambdaRestApp {

    private final GitProperties gitProperties;

    public LambdaRestApp(GitProperties gitProperties){
        this.gitProperties = gitProperties;
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(LambdaRestApp.class);

    public static void main(String[] args) {
        SpringApplication.run(LambdaRestApp.class, args);
    }

    @PostConstruct
    public void logVersion() {
        LOGGER.info("Build {} based on commit {} in branch {}",
                gitProperties.get("build.version"), gitProperties.getCommitId(), gitProperties.getBranch());
    }

    @Bean
    public CommandLineRunner commandLineRunner(ApplicationContext ctx) {
        return args -> {};
    }

}
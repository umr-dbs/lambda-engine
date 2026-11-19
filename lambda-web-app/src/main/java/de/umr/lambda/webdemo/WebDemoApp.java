package de.umr.lambda.webdemo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.util.LinkedHashMap;
import java.util.Map;


@SpringBootApplication
public class WebDemoApp {

    public static void main(String[] args) {
        SpringApplication.run(WebDemoApp.class, args);
    }

    @ControllerAdvice
    public static class Errors {

        @ExceptionHandler(Exception.class)
        public ResponseEntity<Map<String, Object>> onException(Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("ok", false);
            body.put("error", cause.getClass().getSimpleName());
            body.put("message", cause.getMessage() == null ? e.toString() : cause.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
        }
    }
}

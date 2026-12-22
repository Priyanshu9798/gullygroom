package com.gullygroom;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the GullyGroom modular monolith backend.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class GullyGroomApplication {

    public static void main(String[] args) {
        if (!"true".equals(System.getenv("GG_TRACE_SPRING"))) {
            SpringApplication.run(GullyGroomApplication.class, args);
            return;
        }
        SpringApplication application = new SpringApplication(GullyGroomApplication.class);
        try (StartupTrace trace = new StartupTrace()) {
            application.setApplicationStartup(trace);
            application.run(args);
        }
    }
}

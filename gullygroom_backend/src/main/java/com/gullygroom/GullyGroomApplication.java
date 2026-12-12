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
        SpringApplication.run(GullyGroomApplication.class, args);
    }
}

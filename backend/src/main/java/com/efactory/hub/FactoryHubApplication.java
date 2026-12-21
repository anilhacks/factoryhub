package com.efactory.hub;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * factoryHub platform API: one deployable Spring Boot application split into domain modules
 * (one top-level package per module, verified by Spring Modulith in {@code ModularityTests}).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class FactoryHubApplication {

    public static void main(String[] args) {
        SpringApplication.run(FactoryHubApplication.class, args);
    }
}

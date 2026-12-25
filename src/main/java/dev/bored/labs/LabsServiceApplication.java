package dev.bored.labs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the labs service: the apps catalogue (Splitwise-style tools, downloadable utilities) with likes and
 * comments, and the ideas and suggestions board. Only the secured skeleton exists so far; see the README.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class LabsServiceApplication {

    /**
     * Starts the Spring Boot application.
     *
     * @param args command-line arguments passed at startup
     */
    public static void main(String[] args) {
        SpringApplication.run(LabsServiceApplication.class, args);
    }
}

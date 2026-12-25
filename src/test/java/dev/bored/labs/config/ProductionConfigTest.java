package dev.bored.labs.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/**
 * Guards the production {@code application.yml}.
 *
 * <p>The test classpath has its own {@code application.yml} with dummy values, which hides the main one from every
 * other test. A block deleted from the main file therefore passes the build and only shows up when the service starts
 * in Cloud Run, as a missing {@code JwtDecoder}. This test reads the main file directly.</p>
 */
class ProductionConfigTest {

    private static final String JWT = "spring.security.oauth2.resourceserver.jwt.";

    @Test
    void theResourceServerValidatesEs256TokensOfTheAuthServiceForTheApiAudience() throws IOException {
        PropertySource<?> production = new YamlPropertySourceLoader()
                .load("production", new FileSystemResource("src/main/resources/application.yml"))
                .get(0);

        assertThat(production.getProperty(JWT + "issuer-uri")).asString().contains("${AUTH_ISSUER");
        assertThat(production.getProperty(JWT + "jwk-set-uri")).asString().endsWith("/oauth2/jwks");
        assertThat(production.getProperty(JWT + "jws-algorithms")).isEqualTo("ES256");
        assertThat(production.getProperty(JWT + "audiences")).isEqualTo("bored-api");
    }
}

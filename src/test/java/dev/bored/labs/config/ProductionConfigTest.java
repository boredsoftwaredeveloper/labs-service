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
 * <p>The integration tests boot on this file (they have no {@code application.yml} of their own), so a block deleted
 * from it already stops every one of them, as a context that does not start ({@code No qualifying bean of type
 * JwtDecoder}). This test reads the file directly and names the missing setting instead.</p>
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

package dev.bored.labs.common.dev;

import javax.crypto.SecretKey;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * DEV ONLY (profile "dev"): verifies the throwaway HS256 tokens minted by {@code /dev/token}, so labs features can be
 * run locally without the auth service. In every other profile the real ES256 decoder from the auth service is used.
 */
@Profile("dev")
@Configuration
public class DevJwtConfig {

    @Bean
    JwtDecoder devJwtDecoder(SecretKey key) {
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }
}

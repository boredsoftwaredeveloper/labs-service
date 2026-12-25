package dev.bored.labs.common.dev;

import java.security.SecureRandom;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * DEV ONLY (profile "dev"): a random HS256 key generated on every start, shared by the token endpoint and the decoder.
 * Nothing secret is committed; tokens minted before a restart simply stop working.
 */
@Profile("dev")
@Configuration
public class DevSigningKey {

    @Bean
    SecretKey hmacSigningKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}

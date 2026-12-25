package dev.bored.labs.common.dev;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import javax.crypto.SecretKey;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * DEV ONLY (profile "dev"): stands in for the auth service's sign-in by minting a token for any email.
 * It does not exist in other profiles, so it cannot be reached in production.
 */
@Profile("dev")
@RestController
public class DevTokenController {

    private final JwtEncoder encoder;

    public DevTokenController(SecretKey key) {
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @GetMapping("/dev/token")
    public Map<String, String> token(@RequestParam String email, @RequestParam(required = false) String name) {
        Instant now = Instant.now();
        String displayName = (name == null || name.isBlank()) ? capitalise(email.split("@")[0]) : name;
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("dev-labs")
                .subject(email)
                .audience(java.util.List.of("bored-api"))
                .claim("email", email)
                .claim("email_verified", true)
                .claim("name", displayName)
                .issuedAt(now)
                .expiresAt(now.plus(8, ChronoUnit.HOURS))
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return Map.of("token", token);
    }

    private static String capitalise(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}

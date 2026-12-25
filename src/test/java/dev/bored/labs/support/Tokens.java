package dev.bored.labs.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.Map;
import java.util.UUID;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Authentication for the integration tests: a verified token whose {@code sub} is the account's id. */
public final class Tokens {

    private Tokens() {
    }

    /** The request is made by the account with this id, as the gateway would forward it. */
    public static RequestPostProcessor as(UUID sub) {
        return jwt().jwt(token -> token.subject(sub.toString()));
    }

    /** The same, with more claims in the token, to prove that no response repeats them. */
    public static RequestPostProcessor asWithClaims(UUID sub, Map<String, Object> claims) {
        return jwt().jwt(token -> token.subject(sub.toString()).claims(all -> all.putAll(claims)));
    }
}

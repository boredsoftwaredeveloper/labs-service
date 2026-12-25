package dev.bored.labs.common.security;

import dev.bored.common.exception.UnauthorizedException;
import dev.bored.common.util.StringUtils;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Who is calling, read from the verified access token and nowhere else. Ownership of every record is the token's
 * {@code sub}, which the auth service issues as the account's UUID; a token with anything else in it is refused, so a
 * request that cannot be tied to an account never reaches the data.
 *
 * @param sub the account's id
 */
public record Caller(UUID sub) {

    private static final String SIGN_IN = "Sign in to continue.";

    /**
     * The caller of the current request.
     *
     * @return the account that owns the verified token
     * @throws UnauthorizedException when there is no JWT, or its {@code sub} is not a canonical UUID
     */
    public static Caller current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken token)) {
            throw new UnauthorizedException(SIGN_IN);
        }
        return from(token.getToken());
    }

    static Caller from(Jwt jwt) {
        String claim = jwt.getSubject();
        if (StringUtils.isBlank(claim)) {
            throw new UnauthorizedException(SIGN_IN);
        }
        try {
            UUID sub = UUID.fromString(claim);
            if (sub.toString().equals(claim)) {
                return new Caller(sub);
            }
        } catch (IllegalArgumentException notAUuid) {
            // refused below, like every other unusable subject
        }
        throw new UnauthorizedException(SIGN_IN);
    }
}

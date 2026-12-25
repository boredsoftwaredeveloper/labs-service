package dev.bored.labs.common.security;

import dev.bored.common.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Who is calling, read from the verified access token. Shared by every labs feature so each one resolves the
 * signed-in person the same way (email is the identity; an unverified email is never trusted).
 *
 * @param email the verified email address
 * @param name  the display name claim, or {@code null} when the token carries none
 */
public record JwtIdentity(String email, String name) {

    /**
     * The signed-in person for the current request.
     *
     * @return the identity from the current JWT
     * @throws UnauthorizedException when there is no JWT, no email claim, or the email is not verified
     */
    public static JwtIdentity current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken token)) {
            throw new UnauthorizedException("Sign in to continue.");
        }
        return from(token.getToken());
    }

    static JwtIdentity from(Jwt jwt) {
        String email = jwt.getClaimAsString("email");
        if (email == null || email.isBlank()) {
            throw new UnauthorizedException("Your sign-in doesn\u2019t include an email address, so we can\u2019t match you to your data.");
        }
        Object verified = jwt.getClaim("email_verified");
        if (Boolean.FALSE.equals(verified) || "false".equals(verified)) {
            throw new UnauthorizedException("Your email address hasn\u2019t been verified.");
        }
        return new JwtIdentity(email, jwt.getClaimAsString("name"));
    }
}

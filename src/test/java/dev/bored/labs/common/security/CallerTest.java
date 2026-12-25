package dev.bored.labs.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.common.exception.UnauthorizedException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

class CallerTest {

    private static final UUID SUB = UUID.fromString("7c9e2d41-3b58-4f6a-a1d0-5e8b94c2f307");

    private static Jwt jwt(String subject) {
        Jwt.Builder token = Jwt.withTokenValue("token").header("alg", "none").claim("scope", "labs");
        if (subject != null) {
            token.subject(subject);
        }
        return token.build();
    }

    @AfterEach
    void clearTheSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theCallerIsTheAccountNamedByACanonicalUuidSubject() {
        assertThat(Caller.from(jwt(SUB.toString())).sub()).isEqualTo(SUB);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "user", "alice@example.com", "7c9e2d41", "1-1-1-1-1",
            "7C9E2D41-3B58-4F6A-A1D0-5E8B94C2F307", " 7c9e2d41-3b58-4f6a-a1d0-5e8b94c2f307"})
    void aSubjectThatIsNotACanonicalUuidIsRefused(String subject) {
        assertThatThrownBy(() -> Caller.from(jwt(subject)))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Sign in to continue.");
    }

    @Test
    void theCurrentCallerComesFromTheTokenOfTheSecurityContext() {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt(SUB.toString())));

        assertThat(Caller.current()).isEqualTo(new Caller(SUB));
    }

    @Test
    void withoutAJwtAuthenticationThereIsNoCaller() {
        assertThatThrownBy(Caller::current).isInstanceOf(UnauthorizedException.class);

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("user", "n/a"));
        assertThatThrownBy(Caller::current).isInstanceOf(UnauthorizedException.class);
    }
}

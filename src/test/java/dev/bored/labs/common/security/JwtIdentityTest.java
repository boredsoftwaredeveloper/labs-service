package dev.bored.labs.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.common.exception.UnauthorizedException;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;

class JwtIdentityTest {

    private static Jwt jwt(Map<String, Object> claims) {
        return new Jwt("t", Instant.now(), Instant.now().plusSeconds(60), Map.of("alg", "none"), claims);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void readsEmailAndName() {
        JwtIdentity id = JwtIdentity.from(jwt(Map.of("sub", "1", "email", "a@x.com", "name", "Ann", "email_verified", true)));
        assertThat(id.email()).isEqualTo("a@x.com");
        assertThat(id.name()).isEqualTo("Ann");
    }

    @Test
    void nameIsOptional() {
        assertThat(JwtIdentity.from(jwt(Map.of("sub", "1", "email", "a@x.com"))).name()).isNull();
    }

    @Test
    void rejectsAMissingEmail() {
        assertThatThrownBy(() -> JwtIdentity.from(jwt(Map.of("sub", "1")))).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> JwtIdentity.from(jwt(Map.of("sub", "1", "email", " ")))).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void rejectsAnUnverifiedEmail() {
        assertThatThrownBy(() -> JwtIdentity.from(jwt(Map.of("sub", "1", "email", "a@x.com", "email_verified", false))))
                .isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> JwtIdentity.from(jwt(Map.of("sub", "1", "email", "a@x.com", "email_verified", "false"))))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void currentUsesTheSecurityContext() {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt(Map.of("sub", "1", "email", "a@x.com"))));
        assertThat(JwtIdentity.current().email()).isEqualTo("a@x.com");
    }

    @Test
    void currentRejectsANonJwtAuthentication() {
        assertThatThrownBy(JwtIdentity::current).isInstanceOf(UnauthorizedException.class);
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u", "p"));
        assertThatThrownBy(JwtIdentity::current).isInstanceOf(UnauthorizedException.class);
    }
}

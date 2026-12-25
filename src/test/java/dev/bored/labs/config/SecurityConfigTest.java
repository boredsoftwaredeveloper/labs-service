package dev.bored.labs.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;

/**
 * Unit tests for {@link SecurityConfig#forwardedFirstBearerResolver()}.
 *
 * <p>Validates the header-priority contract used behind the gateway on Cloud Run: the gateway puts the Google ID token
 * in the standard {@code Authorization} header and the caller's access token in {@code X-Forwarded-Authorization}.
 * Spring Security must pick the forwarded header so it never tries to validate the Google token.</p>
 */
class SecurityConfigTest {

    private final BearerTokenResolver resolver = new SecurityConfig().forwardedFirstBearerResolver();

    @Test
    void resolvesFromForwardedHeaderWhenBothHeadersArePresent() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-Authorization", "Bearer user-access-token");
        request.addHeader("Authorization", "Bearer google-id-token");

        assertThat(resolver.resolve(request)).isEqualTo("user-access-token");
    }

    @Test
    void fallsBackToAuthorizationWhenThereIsNoForwardedHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer direct-user-token");

        assertThat(resolver.resolve(request)).isEqualTo("direct-user-token");
    }

    @Test
    void returnsNullWhenTheForwardedHeaderIsPresentButNotBearer() {
        // The forwarded header wins even when unusable: the caller must not silently fall through to Authorization.
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-Authorization", "Basic Zm9vOmJhcg==");
        request.addHeader("Authorization", "Bearer should-be-ignored");

        assertThat(resolver.resolve(request)).isNull();
    }

    @Test
    void returnsNullWhenTheForwardedHeaderIsBlank() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-Authorization", "   ");

        assertThat(resolver.resolve(request)).isNull();
    }

    @Test
    void returnsNullWhenNeitherHeaderIsPresent() {
        assertThat(resolver.resolve(new MockHttpServletRequest())).isNull();
    }

    @Test
    void returnsNullWhenAuthorizationUsesAnotherScheme() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Basic Zm9vOmJhcg==");

        assertThat(resolver.resolve(request)).isNull();
    }

    @Test
    void theBearerSchemeIsMatchedCaseInsensitively() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-Authorization", "bearer lowercase-token");

        assertThat(resolver.resolve(request)).isEqualTo("lowercase-token");
    }

    @Test
    void returnsNullWhenTheBearerTokenIsEmpty() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-Authorization", "Bearer ");

        assertThat(resolver.resolve(request)).isNull();
    }
}

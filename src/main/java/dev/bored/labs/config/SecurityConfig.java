package dev.bored.labs.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.util.StringUtils;

/**
 * Spring Security configuration for the labs REST API.
 * <p>
 * Validates the JWTs issued by the auth service on every request. The decoder is built by Spring Boot from
 * {@code spring.security.oauth2.resourceserver.jwt.*} (ES256 signature, issuer and the {@code bored-api} audience);
 * common-lib adds the {@code roles} claim as {@code ROLE_*} authorities and the revoked-session check. Reads are
 * public so anyone can browse; every write needs a valid token, and the controllers added later decide which role.
 * </p>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private static final String BEARER_PREFIX = "Bearer ";

    /**
     * Defines the HTTP security filter chain.
     *
     * @param http   the {@link HttpSecurity} to configure
     * @param errors answers 401 and 403 with the same JSON body as every other error
     * @return the built {@link SecurityFilterChain}
     * @throws Exception if configuration fails
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, SecurityErrorHandlers errors) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers
                        .frameOptions(f -> f.deny())
                        .contentTypeOptions(Customizer.withDefaults())
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .httpStrictTransportSecurity(h -> h.includeSubDomains(true).maxAgeInSeconds(31_536_000)))
                .authorizeHttpRequests(auth -> auth
                        // Public: the guest calculators take no session and keep nothing. Must come before the rule below.
                        .requestMatchers(HttpMethod.POST, "/api/v1/expenses/guest/**").permitAll()
                        // Private features: personal data, so even reads need a valid JWT. Must come before the public GET rule.
                        .requestMatchers("/api/v1/expenses/**").authenticated()
                        // Public: all GET requests under /api (visitors can browse)
                        .requestMatchers(HttpMethod.GET, "/api/**").permitAll()
                        // Public: actuator health + info
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        // Everything else (POST, PUT, DELETE) requires a valid JWT
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(errors).accessDeniedHandler(errors))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors)
                        .bearerTokenResolver(forwardedFirstBearerResolver())
                        .jwt(Customizer.withDefaults()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .build();
    }

    /**
     * Resolves the bearer token for Spring Security.
     * <p>
     * When routed through the API Gateway on Cloud Run, the {@code Authorization} header carries the Google-signed OIDC
     * ID token that Cloud Run uses for service-to-service ingress auth. That token is meant for Cloud Run, not for
     * this service. The gateway puts the signed-in user's access token in {@code X-Forwarded-Authorization}; it is read
     * first so Spring Security never sees the Google token. The standard {@code Authorization} header is the fallback
     * for local development and for clients that reach the service without the gateway.
     * </p>
     *
     * @return a {@link BearerTokenResolver} that prefers {@code X-Forwarded-Authorization}
     */
    @Bean
    public BearerTokenResolver forwardedFirstBearerResolver() {
        return request -> {
            String forwarded = request.getHeader("X-Forwarded-Authorization");
            if (forwarded != null) {
                return extractBearer(forwarded);
            }
            return extractBearer(request.getHeader(HttpHeaders.AUTHORIZATION));
        };
    }

    private static String extractBearer(String headerValue) {
        if (!StringUtils.hasText(headerValue) || !headerValue.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return null;
        }
        String token = headerValue.substring(BEARER_PREFIX.length()).trim();
        return StringUtils.hasText(token) ? token : null;
    }
}

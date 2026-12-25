package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.bored.labs.config.SecurityErrorHandlers;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.ResultActions;

/** Every error a client can get has the one body of the contract: {@code status, error, message, timestamp, path}. */
class ErrorEnvelopeIT extends AbstractIntegrationTest {

    /** Over the 16 KB limit. */
    private static final String OVERSIZED_BODY = "{\"name\":\"" + "x".repeat(17_000) + "\"}";

    @Autowired
    private SecurityErrorHandlers securityErrors;

    private static void assertEnvelope(ResultActions result, int status, String error, String message) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").value(error))
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.path").isString());
    }

    @Test
    void aRequestWithoutATokenIs401WithTheJsonBodyAndABearerChallenge() throws Exception {
        ResultActions result = mvc.perform(get("/api/v1/expenses/overview"));

        assertEnvelope(result, 401, "Unauthorized", "Sign in to continue.");
        result.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.path").value("/api/v1/expenses/overview"));
    }

    @Test
    void aRequestWithAnInvalidTokenIs401WithTheSameBody() throws Exception {
        ResultActions result = mvc.perform(get("/api/v1/expenses/overview")
                .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"));

        assertEnvelope(result, 401, "Unauthorized", "Sign in to continue.");
    }

    @Test
    void aWriteElsewhereWithoutATokenAlsoGetsTheJsonBody() throws Exception {
        ResultActions result = mvc.perform(post("/api/v1/apps").contentType(MediaType.APPLICATION_JSON).content("{}"));

        assertEnvelope(result, 401, "Unauthorized", "Sign in to continue.");
    }

    @Test
    void aBodyOverTheLimitIs413WithTheJsonBody() throws Exception {
        ResultActions result = mvc.perform(post("/api/v1/expenses/people").with(as(UUID.randomUUID()))
                .contentType(MediaType.APPLICATION_JSON).content(OVERSIZED_BODY));

        assertEnvelope(result, 413, "Payload Too Large", "The request is too large.");
    }

    @Test
    void anOversizedBodyWithoutATokenIs401BecauseTheBodyIsNotReadBeforeSignIn() throws Exception {
        ResultActions result = mvc.perform(post("/api/v1/expenses/people")
                .contentType(MediaType.APPLICATION_JSON).content(OVERSIZED_BODY));

        assertEnvelope(result, 401, "Unauthorized", "Sign in to continue.");
    }

    @Test
    void aRefusedAccessIs403WithTheJsonBody() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/expenses/overview");
        MockHttpServletResponse response = new MockHttpServletResponse();

        securityErrors.handle(request, response, new AccessDeniedException("denied"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
        assertThat(response.getContentAsString())
                .contains("\"status\":403", "\"error\":\"Forbidden\"", "\"message\":\"Access denied\"",
                        "\"timestamp\"", "\"path\":\"/api/v1/expenses/overview\"");
    }
}

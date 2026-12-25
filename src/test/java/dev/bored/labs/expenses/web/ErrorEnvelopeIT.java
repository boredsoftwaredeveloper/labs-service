package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static dev.bored.labs.support.Tokens.asWithClaims;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.bored.labs.config.SecurityErrorHandlers;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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

    @Test
    void aRuleBrokenInTheBodyIs400WithTheEnvelope() throws Exception {
        ResultActions result = mvc.perform(put(API + "/me").with(as(UUID.randomUUID()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"\",\"defaultCurrency\":\"INR\"}"));

        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(startsWith("Check the details you entered: label")))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.path").isString());
    }

    @Test
    void aBadIdIs400WithTheEnvelope() throws Exception {
        ResultActions result = mvc.perform(delete(API + "/people/not-an-id").with(as(UUID.randomUUID())));

        assertEnvelope(result, 400, "Bad Request", "That id isn't valid.");
    }

    @Test
    void anUnknownIdIs404WithTheEnvelope() throws Exception {
        ResultActions result = mvc.perform(delete(API + "/people/" + UUID.randomUUID()).with(as(UUID.randomUUID())));

        assertEnvelope(result, 404, "Not Found", "That person does not exist.");
    }

    @Test
    void aConflictIs409WithTheEnvelope() throws Exception {
        UUID sub = UUID.randomUUID();
        String self = json(mvc.perform(get(API + "/me").with(as(sub)))).get("selfPersonId").asText();

        ResultActions result = mvc.perform(delete(API + "/people/" + self).with(as(sub)));

        assertEnvelope(result, 409, "Conflict", "The id is the owner's own record. It cannot be deleted.");
    }

    @Test
    void anUnknownGroupIs404WithTheEnvelope() throws Exception {
        ResultActions result = mvc.perform(get(API + "/groups/" + UUID.randomUUID()).with(as(UUID.randomUUID())));

        assertEnvelope(result, 404, "Not Found", "That group does not exist.");
    }

    @Test
    void aStaleVersionIs409WithTheEnvelope() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID group = createGroup(sub, "Goa trip", "INR");

        ResultActions result = mvc.perform(put(API + "/groups/" + group).with(as(sub))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Goa\",\"currency\":\"INR\",\"version\":7}"));

        assertEnvelope(result, 409, "Conflict", "This was changed after you read it. Reload and try again.");
    }

    @Test
    void noResponseRepeatsTheClaimsOfTheToken() throws Exception {
        UUID sub = UUID.randomUUID();
        Map<String, Object> claims = Map.of(
                "email", "claim.email@example.test", "email_verified", true, "name", "Claim Name",
                "given_name", "ClaimGiven", "preferred_username", "claim.user");
        List<MockHttpServletRequestBuilder> requests = List.of(
                get(API + "/me"),
                put(API + "/me").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Asha\",\"defaultCurrency\":\"INR\"}"),
                put(API + "/me").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"\",\"defaultCurrency\":\"INR\"}"),
                get(API + "/overview"),
                get(API + "/people"),
                get(API + "/people/balances"),
                post(API + "/people").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ben\",\"email\":\"ben@example.com\"}"),
                put(API + "/people/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ben\"}"),
                delete(API + "/people/not-an-id"),
                delete(API + "/people/" + UUID.randomUUID()),
                get(API + "/groups"),
                post(API + "/groups").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Goa\",\"currency\":\"INR\"}"),
                get(API + "/groups/" + UUID.randomUUID()),
                put(API + "/groups/" + UUID.randomUUID() + "/members/" + UUID.randomUUID()),
                post(API + "/people").contentType(MediaType.APPLICATION_JSON).content(OVERSIZED_BODY));

        for (MockHttpServletRequestBuilder request : requests) {
            String body = mvc.perform(request.with(asWithClaims(sub, claims))).andReturn().getResponse().getContentAsString();

            assertThat(body).doesNotContain(sub.toString(), "claim.email@example.test", "Claim Name", "ClaimGiven",
                    "claim.user");
        }
    }
}

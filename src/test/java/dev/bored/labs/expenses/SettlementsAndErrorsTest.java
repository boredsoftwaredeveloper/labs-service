package dev.bored.labs.expenses;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Payments, and the error shape the expenses UI relies on ({"error", "message"}). */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:flowtest;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class SettlementsAndErrorsTest {

    @Autowired
    MockMvc mvc;

    private static RequestPostProcessor as(String email) {
        return jwt().jwt(j -> j.claim("email", email));
    }

    private int newGroup(String owner, String other) throws Exception {
        String body = mvc.perform(post("/api/v1/expenses/groups").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pay\",\"currency\":\"USD\",\"memberEmails\":[\"" + other + "\"]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void recordsAndListsPayments() throws Exception {
        int g = newGroup("pay-a@example.com", "pay-b@example.com");
        mvc.perform(post("/api/v1/expenses/groups/" + g + "/settlements").with(as("pay-a@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromEmail\":\"pay-b@example.com\",\"toEmail\":\"pay-a@example.com\",\"amount\":12.50}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/expenses/groups/" + g + "/settlements").with(as("pay-b@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].amount").value(12.5));
    }

    @Test
    void aNonMemberSeesNotFound() throws Exception {
        int g = newGroup("err-a@example.com", "err-b@example.com");
        mvc.perform(get("/api/v1/expenses/groups/" + g + "/settlements").with(as("stranger@example.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    @Test
    void invalidBodiesAreExplained() throws Exception {
        int g = newGroup("bad-a@example.com", "bad-b@example.com");
        mvc.perform(post("/api/v1/expenses/groups/" + g + "/settlements").with(as("bad-a@example.com"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fromEmail\":\"nope\",\"amount\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"));
        mvc.perform(post("/api/v1/expenses/groups/" + g + "/settlements").with(as("bad-a@example.com"))
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("couldn")));
    }

    @Test
    void aTokenWithoutAnEmailIsUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/expenses/groups").with(jwt().jwt(j -> j.claim("sub", "x"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    void unverifiedEmailsAreRejected() throws Exception {
        mvc.perform(get("/api/v1/expenses/groups").with(jwt().jwt(j -> j.claim("email", "u@example.com").claim("email_verified", false))))
                .andExpect(status().isUnauthorized());
    }
}

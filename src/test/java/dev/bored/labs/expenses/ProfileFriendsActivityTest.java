package dev.bored.labs.expenses;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

/** Profile edits, the friends view and the cross-group activity feed, through HTTP, security and a real database. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flowtest;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
class ProfileFriendsActivityTest {

    @Autowired
    MockMvc mvc;

    private static RequestPostProcessor as(String email) {
        return jwt().jwt(j -> j.claim("email", email));
    }

    private static RequestPostProcessor asNamed(String email, String name) {
        return jwt().jwt(j -> j.claim("email", email).claim("name", name));
    }

    @Test
    void aChosenDisplayNameSurvivesTheTokensNameAndACurrencyCanBeSet() throws Exception {
        mvc.perform(get("/api/v1/expenses/me").with(asNamed("hank@example.com", "Hank From Portal")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Hank From Portal"))
                .andExpect(jsonPath("$.defaultCurrency").doesNotExist());

        mvc.perform(patch("/api/v1/expenses/me").with(asNamed("hank@example.com", "Hank From Portal"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Hank H\",\"defaultCurrency\":\"inr\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.displayName").value("Hank H"))
                .andExpect(jsonPath("$.defaultCurrency").value("INR"));

        // The portal keeps sending its own name; the person's choice must win.
        mvc.perform(get("/api/v1/expenses/me").with(asNamed("hank@example.com", "Hank From Portal")))
                .andExpect(jsonPath("$.displayName").value("Hank H"))
                .andExpect(jsonPath("$.defaultCurrency").value("INR"));

        // A blank name hands control back to the portal.
        mvc.perform(patch("/api/v1/expenses/me").with(asNamed("hank@example.com", "Hank From Portal"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"  \"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/expenses/me").with(asNamed("hank@example.com", "Hank From Portal")))
                .andExpect(jsonPath("$.displayName").value("Hank From Portal"))
                .andExpect(jsonPath("$.defaultCurrency").value("INR"));
    }

    @Test
    void anUnknownCurrencyIsRejected() throws Exception {
        mvc.perform(patch("/api/v1/expenses/me").with(as("hank@example.com"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"defaultCurrency\":\"ZZZ\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void friendsAndActivityFollowTheLedger() throws Exception {
        String created = mvc.perform(post("/api/v1/expenses/groups").with(as("ivy@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Flat\",\"currency\":\"USD\",\"memberEmails\":[\"jack@example.com\"]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int groupId = JsonPath.read(created, "$.id");

        // Ivy pays 100.00 and splits it with Jack: Jack owes Ivy 50.00.
        mvc.perform(post("/api/v1/expenses/groups/" + groupId + "/expenses").with(as("ivy@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Groceries","amount":100.00,"paidByEmail":"ivy@example.com","splitType":"EQUAL",
                                 "splits":[{"email":"ivy@example.com"},{"email":"jack@example.com"}]}"""))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/expenses/friends").with(as("ivy@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].user.email").value("jack@example.com"))
                .andExpect(jsonPath("$[0].balances[0].currency").value("USD"))
                .andExpect(jsonPath("$[0].balances[0].net").value(50.0))
                .andExpect(jsonPath("$[0].groups[0].groupName").value("Flat"));
        mvc.perform(get("/api/v1/expenses/friends").with(as("jack@example.com")))
                .andExpect(jsonPath("$[0].user.email").value("ivy@example.com"))
                .andExpect(jsonPath("$[0].balances[0].net").value(-50.0));

        // Jack pays Ivy back outside the app and records it.
        mvc.perform(post("/api/v1/expenses/groups/" + groupId + "/settlements").with(as("jack@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromEmail\":\"jack@example.com\",\"toEmail\":\"ivy@example.com\",\"amount\":50.00}"))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/expenses/friends").with(as("ivy@example.com")))
                .andExpect(jsonPath("$[0].balances[0].net").value(0.0));

        // Feed: newest first, so the payment comes before the expense, and "myPosition" is from the caller's point of view.
        mvc.perform(get("/api/v1/expenses/activity").with(as("ivy@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].type").value("PAYMENT"))
                .andExpect(jsonPath("$[0].paidBy.email").value("jack@example.com"))
                .andExpect(jsonPath("$[0].to.email").value("ivy@example.com"))
                .andExpect(jsonPath("$[1].type").value("EXPENSE"))
                .andExpect(jsonPath("$[1].description").value("Groceries"))
                .andExpect(jsonPath("$[1].groupName").value("Flat"))
                .andExpect(jsonPath("$[1].myPosition").value(50.0));
        mvc.perform(get("/api/v1/expenses/activity").with(as("jack@example.com")))
                .andExpect(jsonPath("$[1].myPosition").value(-50.0));
        mvc.perform(get("/api/v1/expenses/activity?limit=1").with(as("ivy@example.com")))
                .andExpect(jsonPath("$", hasSize(1)));

        // Someone outside every group sees nothing.
        mvc.perform(get("/api/v1/expenses/activity").with(as("outsider@example.com")))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/expenses/friends").with(as("outsider@example.com")))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void theNewEndpointsNeedASignIn() throws Exception {
        mvc.perform(get("/api/v1/expenses/friends")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/expenses/activity")).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/expenses/me").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
    }
}

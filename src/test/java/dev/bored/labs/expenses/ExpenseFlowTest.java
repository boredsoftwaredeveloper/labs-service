package dev.bored.labs.expenses;

import static org.hamcrest.Matchers.hasItem;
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

/** End to end through HTTP, security and a real (in-memory) database. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flowtest;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
class ExpenseFlowTest {

    @Autowired
    MockMvc mvc;

    private static RequestPostProcessor as(String email) {
        return jwt().jwt(j -> j.claim("email", email));
    }

    @Test
    void requestsWithoutATokenAreRejected() throws Exception {
        mvc.perform(get("/api/v1/expenses/groups")).andExpect(status().isUnauthorized());
    }

    @Test
    void addingExpensesAndSimplifyingDebts() throws Exception {
        String created = mvc.perform(post("/api/v1/expenses/groups").with(as("alice@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Trip","currency":"USD","memberEmails":["bob@example.com","carol@example.com"]}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        int groupId = JsonPath.read(created, "$.id");

        // Alice pays 90.00 for all three, then Bob pays 30.00 for all three.
        addEqualExpense(groupId, "alice@example.com", "Hotel", "90.00");
        addEqualExpense(groupId, "bob@example.com", "Taxi", "30.00");

        // Net: Alice +50, Bob -10, Carol -40.
        // Without simplifying that is 3 pairwise debts; simplified it is 2 payments.
        mvc.perform(get("/api/v1/expenses/groups/" + groupId + "/balances").with(as("alice@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balances[?(@.user.email=='alice@example.com')].net").value(hasItem(50.0)))
                .andExpect(jsonPath("$.original.length()").value(3))
                .andExpect(jsonPath("$.simplified.length()").value(2));

        // Carol pays Alice 40.00 outside the app and records it: only Bob's 10.00 is left.
        mvc.perform(post("/api/v1/expenses/groups/" + groupId + "/settlements").with(as("carol@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fromEmail":"carol@example.com","toEmail":"alice@example.com","amount":40.00}"""))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/expenses/groups/" + groupId + "/balances").with(as("bob@example.com")))
                .andExpect(jsonPath("$.simplified.length()").value(1))
                .andExpect(jsonPath("$.simplified[0].amount").value(10.0));
    }

    @Test
    void outsidersCannotSeeAGroup() throws Exception {
        String created = mvc.perform(post("/api/v1/expenses/groups").with(as("erin@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Private\",\"currency\":\"EUR\"}"))
                .andReturn().getResponse().getContentAsString();
        int groupId = JsonPath.read(created, "$.id");
        mvc.perform(get("/api/v1/expenses/groups/" + groupId).with(as("mallory@example.com"))).andExpect(status().isNotFound());
    }

    @Test
    void percentagesThatDontAddUpAreRejectedWithAClearMessage() throws Exception {
        String created = mvc.perform(post("/api/v1/expenses/groups").with(as("frank@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Lunch\",\"currency\":\"USD\",\"memberEmails\":[\"gina@example.com\"]}"))
                .andReturn().getResponse().getContentAsString();
        int groupId = JsonPath.read(created, "$.id");
        mvc.perform(post("/api/v1/expenses/groups/" + groupId + "/expenses").with(as("frank@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Lunch","amount":20.00,"paidByEmail":"frank@example.com","splitType":"PERCENT",
                                 "splits":[{"email":"frank@example.com","value":50},{"email":"gina@example.com","value":40}]}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Percentages add up to 90%. They need to total 100%."));
    }

    private void addEqualExpense(int groupId, String payer, String description, String amount) throws Exception {
        mvc.perform(post("/api/v1/expenses/groups/" + groupId + "/expenses").with(as(payer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"%s","amount":%s,"paidByEmail":"%s","splitType":"EQUAL",
                                 "splits":[{"email":"alice@example.com"},{"email":"bob@example.com"},{"email":"carol@example.com"}]}"""
                                .formatted(description, amount, payer)))
                .andExpect(status().isCreated());
    }
}

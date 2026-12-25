package dev.bored.labs.expenses;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

/** Editing an expense, renaming a group, leaving or removing people, and deleting a group. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flowtest;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password="
})
@AutoConfigureMockMvc
class GroupSettingsAndEditTest {

    @Autowired
    MockMvc mvc;

    private static RequestPostProcessor as(String email) {
        return jwt().jwt(j -> j.claim("email", email));
    }

    private int newGroup(String owner, String currency, String... others) throws Exception {
        String members = others.length == 0 ? "" : ",\"memberEmails\":[\"" + String.join("\",\"", others) + "\"]";
        String created = mvc.perform(post("/api/v1/expenses/groups").with(as(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"G\",\"currency\":\"" + currency + "\"" + members + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private int equalExpense(int groupId, String payer, String amount, String... people) throws Exception {
        StringBuilder splits = new StringBuilder();
        for (String p : people) splits.append(splits.length() == 0 ? "" : ",").append("{\"email\":\"").append(p).append("\"}");
        String body = mvc.perform(post("/api/v1/expenses/groups/" + groupId + "/expenses").with(as(payer)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\":\"Dinner\",\"amount\":" + amount + ",\"paidByEmail\":\"" + payer
                                + "\",\"splitType\":\"EQUAL\",\"splits\":[" + splits + "]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private int memberId(int groupId, String email) throws Exception {
        String body = mvc.perform(get("/api/v1/expenses/groups/" + groupId).with(as("rae@example.com"))).andReturn().getResponse().getContentAsString();
        net.minidev.json.JSONArray ids = JsonPath.read(body, "$.members[?(@.email=='" + email + "')].id");
        return ((Number) ids.get(0)).intValue();
    }

    @Test
    void anExpenseCanBeEditedInPlaceAndBalancesFollow() throws Exception {
        int g = newGroup("kate@example.com", "USD", "leo@example.com");
        int e = equalExpense(g, "kate@example.com", "100.00", "kate@example.com", "leo@example.com");

        // Change it to 60.00 split 1:2 by shares, paid by Leo instead.
        mvc.perform(put("/api/v1/expenses/groups/" + g + "/expenses/" + e).with(as("kate@example.com")).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"description":"Dinner (fixed)","amount":60.00,"paidByEmail":"leo@example.com","splitType":"SHARES",
                                 "splits":[{"email":"kate@example.com","value":1},{"email":"leo@example.com","value":2}]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(e))
                .andExpect(jsonPath("$.description").value("Dinner (fixed)"))
                .andExpect(jsonPath("$.paidBy.email").value("leo@example.com"))
                .andExpect(jsonPath("$.splits.length()").value(2));
        mvc.perform(get("/api/v1/expenses/groups/" + g + "/expenses").with(as("kate@example.com")))
                .andExpect(jsonPath("$", hasSize(1)));
        // Kate owes Leo her third of 60.00.
        mvc.perform(get("/api/v1/expenses/groups/" + g + "/balances").with(as("kate@example.com")))
                .andExpect(jsonPath("$.simplified[0].amount").value(20.0))
                .andExpect(jsonPath("$.simplified[0].from.email").value("kate@example.com"));
    }

    @Test
    void onlyTheAuthorOrPayerMayEditAndInvalidEditsAreRejected() throws Exception {
        int g = newGroup("mia@example.com", "USD", "ned@example.com", "oli@example.com");
        int e = equalExpense(g, "mia@example.com", "30.00", "mia@example.com", "ned@example.com", "oli@example.com");
        String body = "{\"description\":\"x\",\"amount\":30,\"paidByEmail\":\"mia@example.com\",\"splitType\":\"EQUAL\",\"splits\":[{\"email\":\"mia@example.com\"}]}";
        mvc.perform(put("/api/v1/expenses/groups/" + g + "/expenses/" + e).with(as("ned@example.com")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/expenses/groups/" + g + "/expenses/" + e).with(as("zed@example.com")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        mvc.perform(put("/api/v1/expenses/groups/" + g + "/expenses/99999").with(as("mia@example.com")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        // Splitting with someone who isn't in the group is refused, and the expense stays as it was.
        mvc.perform(put("/api/v1/expenses/groups/" + g + "/expenses/" + e).with(as("mia@example.com")).contentType(MediaType.APPLICATION_JSON)
                        .content(body.replace("{\"email\":\"mia@example.com\"}", "{\"email\":\"stranger@example.com\"}")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/expenses/groups/" + g + "/expenses").with(as("mia@example.com")))
                .andExpect(jsonPath("$[0].splits.length()").value(3));
    }

    @Test
    void renamingAndTheCurrencyRule() throws Exception {
        int g = newGroup("pam@example.com", "USD", "quin@example.com");
        mvc.perform(patch("/api/v1/expenses/groups/" + g).with(as("quin@example.com")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  Road trip \",\"currency\":\"eur\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Road trip"))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.createdBy.email").value("pam@example.com"));
        equalExpense(g, "pam@example.com", "10.00", "pam@example.com", "quin@example.com");
        mvc.perform(patch("/api/v1/expenses/groups/" + g).with(as("pam@example.com")).contentType(MediaType.APPLICATION_JSON).content("{\"currency\":\"USD\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("currency can’t change")));
        // Same currency again, or just a rename, is fine once there is money in the group.
        mvc.perform(patch("/api/v1/expenses/groups/" + g).with(as("pam@example.com")).contentType(MediaType.APPLICATION_JSON).content("{\"currency\":\"EUR\",\"name\":\"Trip\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/expenses/groups/" + g).with(as("pam@example.com")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/expenses/groups/" + g).with(as("outsider@example.com")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void leavingAndRemovingPeopleNeedsThemSettledUp() throws Exception {
        int g = newGroup("rae@example.com", "USD", "sam@example.com", "tia@example.com");
        int e = equalExpense(g, "rae@example.com", "30.00", "rae@example.com", "sam@example.com", "tia@example.com");

        // Sam owes Rae, so can't leave yet; and only the creator may remove other people.
        int samId = memberId(g, "sam@example.com");
        int tiaId = memberId(g, "tia@example.com");
        mvc.perform(delete("/api/v1/expenses/groups/" + g + "/members/" + samId).with(as("sam@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Record the payments first")));
        mvc.perform(delete("/api/v1/expenses/groups/" + g + "/members/" + samId).with(as("tia@example.com")))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/expenses/groups/" + g + "/members/" + samId).with(as("rae@example.com")))
                .andExpect(status().isBadRequest());

        // Sam pays Rae back, then can leave; the group and history stay readable for everyone else.
        mvc.perform(post("/api/v1/expenses/groups/" + g + "/settlements").with(as("sam@example.com")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromEmail\":\"sam@example.com\",\"toEmail\":\"rae@example.com\",\"amount\":10.00}"))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/v1/expenses/groups/" + g + "/members/" + samId).with(as("sam@example.com"))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/expenses/groups/" + g).with(as("sam@example.com"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/expenses/groups/" + g + "/balances").with(as("rae@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balances", hasSize(2)))
                .andExpect(jsonPath("$.original", hasSize(1)));
        mvc.perform(get("/api/v1/expenses/groups/" + g + "/expenses").with(as("rae@example.com"))).andExpect(jsonPath("$[0].splits.length()").value(3));

        // The creator can remove Tia once she is settled too; the last person can't leave an empty group behind.
        mvc.perform(post("/api/v1/expenses/groups/" + g + "/settlements").with(as("tia@example.com")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromEmail\":\"tia@example.com\",\"toEmail\":\"rae@example.com\",\"amount\":10.00}"))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/v1/expenses/groups/" + g + "/members/" + tiaId).with(as("rae@example.com"))).andExpect(status().isNoContent());
        int raeId = memberId(g, "rae@example.com");
        mvc.perform(delete("/api/v1/expenses/groups/" + g + "/members/" + raeId).with(as("rae@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Delete the group")));
    }

    @Test
    void deletingAGroupIsForTheCreatorAndNeedsSettlingOrForce() throws Exception {
        int g = newGroup("uma@example.com", "USD", "vic@example.com");
        equalExpense(g, "uma@example.com", "40.00", "uma@example.com", "vic@example.com");

        mvc.perform(delete("/api/v1/expenses/groups/" + g).with(as("vic@example.com"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/expenses/groups/" + g).with(as("uma@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("isn’t settled up")));
        mvc.perform(get("/api/v1/expenses/groups/" + g).with(as("uma@example.com"))).andExpect(status().isOk());

        mvc.perform(delete("/api/v1/expenses/groups/" + g + "?force=true").with(as("uma@example.com"))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/expenses/groups/" + g).with(as("uma@example.com"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/expenses/groups").with(as("vic@example.com"))).andExpect(jsonPath("$[?(@.id==" + g + ")]", hasSize(0)));

        // A settled group deletes without force.
        int h = newGroup("uma@example.com", "USD");
        mvc.perform(delete("/api/v1/expenses/groups/" + h).with(as("uma@example.com"))).andExpect(status().isNoContent());
    }
}

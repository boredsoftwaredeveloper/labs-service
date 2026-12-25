package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OverviewIT extends AbstractIntegrationTest {

    private JsonNode overview(UUID sub) throws Exception {
        return json(mvc.perform(get(API + "/overview").with(as(sub))).andExpect(status().isOk()));
    }

    @Test
    void aNewAccountGetsItsProfileAndNothingElseAndTheLedgerIsCreated() throws Exception {
        UUID sub = UUID.randomUUID();

        JsonNode home = overview(sub);

        assertThat(home.fieldNames()).toIterable().containsExactlyInAnyOrder("me", "groups", "totals");
        assertThat(home.get("me").get("label").asText()).isEqualTo("You");
        assertThat(home.get("me").has("defaultCurrency")).as("present, as an explicit null").isTrue();
        assertThat(home.get("me").get("defaultCurrency").isNull()).isTrue();
        assertThat(home.get("groups").isArray()).isTrue();
        assertThat(home.get("groups")).isEmpty();
        assertThat(home.get("totals").isArray()).isTrue();
        assertThat(home.get("totals")).isEmpty();
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.person WHERE owner_sub = :sub AND is_self")
                .param("sub", sub).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void theOverviewSummarisesEveryGroupAndThePositionPerCurrency() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID ben = createPerson(sub, "Ben");
        UUID chen = createPerson(sub, "Chen");
        UUID goa = createGroup(sub, "Goa trip", "INR", ben, chen);
        UUID flat = createGroup(sub, "Flat", "INR", ben);
        createGroup(sub, "Trip", "USD", ben);
        long self = fx.selfOf(sub);
        long benId = fx.internalId("person", ben);
        fx.workedExample(sub, fx.internalId("expense_group", goa), self, benId, fx.internalId("person", chen));
        long rent = fx.expense(sub, fx.internalId("expense_group", flat), benId, 3_000);
        fx.split(sub, fx.internalId("expense_group", flat), rent, self, 1_500);
        fx.split(sub, fx.internalId("expense_group", flat), rent, benId, 1_500);

        JsonNode home = overview(sub);

        JsonNode groups = home.get("groups");
        assertThat(groups).hasSize(3);
        assertThat(groups.get(0).get("name").asText()).isEqualTo("Trip");
        assertThat(groups.get(0).get("myBalanceMinor").asLong()).isZero();
        assertThat(groups.get(1).get("name").asText()).isEqualTo("Flat");
        assertThat(groups.get(1).get("myBalanceMinor").asLong()).isEqualTo(-1_500);
        assertThat(groups.get(1).get("memberCount").asInt()).isEqualTo(2);
        assertThat(groups.get(2).get("name").asText()).isEqualTo("Goa trip");
        assertThat(groups.get(2).get("myBalanceMinor").asLong()).isEqualTo(5_667);
        assertThat(groups.get(2).get("memberCount").asInt()).isEqualTo(3);
        JsonNode totals = home.get("totals");
        assertThat(totals).hasSize(2);
        assertThat(totals.get(0).get("currency").asText()).isEqualTo("INR");
        assertThat(totals.get(0).get("owedToMeMinor").asLong()).isEqualTo(5_667);
        assertThat(totals.get(0).get("iOweMinor").asLong()).isEqualTo(1_500);
        assertThat(totals.get(1).get("currency").asText()).isEqualTo("USD");
        assertThat(totals.get(1).get("owedToMeMinor").asLong()).isZero();
        assertThat(totals.get(1).get("iOweMinor").asLong()).isZero();
    }

    @Test
    void theOverviewOfOneAccountNeverContainsTheGroupsOfAnother() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        createGroup(a, "Secret of A", "INR");
        createGroup(b, "Plans of B", "USD");

        String home = overview(b).toString();

        assertThat(home).contains("Plans of B").doesNotContain("Secret of A");
    }
}

package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PeopleBalancesIT extends AbstractIntegrationTest {

    private JsonNode balances(UUID sub) throws Exception {
        return json(mvc.perform(get(API + "/people/balances").with(as(sub))).andExpect(status().isOk()));
    }

    /** The net of a person in a currency, or null when the person has no entry for it. */
    private static Long net(JsonNode entry, String currency) {
        for (JsonNode byCurrency : entry.get("byCurrency")) {
            if (byCurrency.get("currency").asText().equals(currency)) {
                return byCurrency.get("netMinor").asLong();
            }
        }
        return null;
    }

    private static List<String> order(JsonNode balances) {
        List<String> ids = new ArrayList<>();
        balances.get("people").forEach(entry -> ids.add(entry.get("personId").asText()));
        return ids;
    }

    @Test
    void aNewAccountSeesItsOwnPersonWithNoBalances() throws Exception {
        UUID sub = UUID.randomUUID();

        JsonNode result = balances(sub);

        assertThat(result.fieldNames()).toIterable().containsExactly("people");
        assertThat(result.get("people")).hasSize(1);
        assertThat(result.get("people").get(0).fieldNames()).toIterable()
                .containsExactlyInAnyOrder("personId", "byCurrency");
        assertThat(result.get("people").get(0).get("byCurrency").isArray()).isTrue();
        assertThat(result.get("people").get(0).get("byCurrency")).isEmpty();
    }

    @Test
    void theBalancesFollowTheWorkedExampleAndAPersonInNoGroupHasNone() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID ben = createPerson(sub, "Ben");
        UUID chen = createPerson(sub, "Chen");
        UUID dan = createPerson(sub, "Dan");
        UUID eve = createPerson(sub, "Eve");
        UUID goa = createGroup(sub, "Goa trip", "INR", ben, chen, dan);
        long self = fx.selfOf(sub);
        fx.workedExample(sub, fx.internalId("expense_group", goa), self, fx.internalId("person", ben),
                fx.internalId("person", chen));

        JsonNode result = balances(sub);

        UUID asha = UUID.fromString(json(mvc.perform(get(API + "/me").with(as(sub)))).get("selfPersonId").asText());
        assertThat(order(result)).containsExactly(asha.toString(), ben.toString(), chen.toString(), dan.toString(),
                eve.toString());
        JsonNode people = result.get("people");
        assertThat(net(people.get(0), "INR")).isEqualTo(5_667);
        assertThat(net(people.get(1), "INR")).isEqualTo(-2_334);
        assertThat(net(people.get(2), "INR")).isEqualTo(-3_333);
        assertThat(net(people.get(3), "INR")).as("a member with no activity is zero, not missing").isZero();
        assertThat(people.get(4).get("byCurrency")).as("in no group").isEmpty();
    }

    @Test
    void aPersonInSeveralGroupsIsSummedPerCurrencyAndTheNetsOfOneCurrencyAddUpToZero() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID ben = createPerson(sub, "Ben");
        UUID chen = createPerson(sub, "Chen");
        UUID goa = createGroup(sub, "Goa trip", "INR", ben, chen);
        UUID flat = createGroup(sub, "Flat", "INR", ben);
        UUID trip = createGroup(sub, "Trip", "USD", ben, chen);
        long self = fx.selfOf(sub);
        long benId = fx.internalId("person", ben);
        long chenId = fx.internalId("person", chen);
        fx.workedExample(sub, fx.internalId("expense_group", goa), self, benId, chenId);
        long flatId = fx.internalId("expense_group", flat);
        long rent = fx.expense(sub, flatId, benId, 3_000);
        fx.split(sub, flatId, rent, self, 1_500);
        fx.split(sub, flatId, rent, benId, 1_500);
        long tripId = fx.internalId("expense_group", trip);
        long taxi = fx.expense(sub, tripId, chenId, 900);
        fx.split(sub, tripId, taxi, chenId, 300);
        fx.split(sub, tripId, taxi, benId, 600);

        JsonNode people = balances(sub).get("people");

        JsonNode self0 = people.get(0);
        JsonNode ben1 = people.get(1);
        JsonNode chen2 = people.get(2);
        assertThat(net(self0, "INR")).isEqualTo(5_667 - 1_500);
        assertThat(net(self0, "USD")).as("in a USD group, with no activity").isZero();
        assertThat(net(ben1, "INR")).isEqualTo(-2_334 + 1_500);
        assertThat(net(ben1, "USD")).isEqualTo(-600);
        assertThat(net(chen2, "INR")).isEqualTo(-3_333);
        assertThat(net(chen2, "USD")).isEqualTo(600);
        assertThat(ben1.get("byCurrency")).hasSize(2);
        assertThat(ben1.get("byCurrency").get(0).get("currency").asText()).as("sorted by currency").isEqualTo("INR");
        long inr = 0;
        long usd = 0;
        for (JsonNode person : people) {
            inr += net(person, "INR") == null ? 0 : net(person, "INR");
            usd += net(person, "USD") == null ? 0 : net(person, "USD");
        }
        assertThat(inr).isZero();
        assertThat(usd).isZero();
    }

    @Test
    void theBalancesOfOneAccountNeverContainThePeopleOfAnother() throws Exception {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID personOfA = createPerson(a, "Asha's friend");
        createPerson(b, "Ben's friend");

        assertThat(balances(b).toString()).doesNotContain(personOfA.toString());
        assertThat(balances(b).get("people")).hasSize(2);
    }
}

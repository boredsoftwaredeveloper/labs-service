package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.settlement;
import static dev.bored.labs.support.Bodies.split;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The balances of a group and the ways to settle up, with the numbers of the contract's Goa trip. */
class GroupBalancesIT extends AbstractIntegrationTest {

    private UUID sub;
    private UUID asha;
    private UUID ben;
    private UUID chen;
    private UUID goa;
    private final Map<UUID, String> names = new HashMap<>();

    @BeforeEach
    void theGoaTrip() throws Exception {
        sub = UUID.randomUUID();
        asha = selfPerson(sub);
        ben = createPerson(sub, "Ben");
        chen = createPerson(sub, "Chen");
        goa = createGroup(sub, "Goa trip", "INR", ben, chen);
        names.put(asha, "Asha");
        names.put(ben, "Ben");
        names.put(chen, "Chen");
    }

    /** The four expenses and the payment of the contract's example. */
    private void theTripHappens() throws Exception {
        addExpense(sub, goa, expense("Dinner", 10_001, asha, "EQUAL", "2026-12-22", equally(asha, ben, chen)));
        addExpense(sub, goa, expense("Cottage", 12_000, ben, "EXACT", "2026-12-23",
                split(asha, 7_000L), split(ben, 3_000L), split(chen, 2_000L)));
        addExpense(sub, goa, expense("Fuel", 9_999, chen, "PERCENT", "2026-12-23",
                split(asha, 3_334L), split(ben, 3_333L), split(chen, 3_333L)));
        addExpense(sub, goa, expense("Scooter", 10_000, asha, "SHARES", "2026-12-24",
                split(asha, 1L), split(ben, 2L), split(chen, 4L)));
        addSettlement(sub, goa, settlement(chen, asha, 4_381, "2026-12-25"));
    }

    private JsonNode balances(UUID group) throws Exception {
        return json(mvc.perform(get(API + "/groups/" + group + "/balances").with(as(sub))).andExpect(status().isOk()));
    }

    private List<String> nets(JsonNode answer) {
        List<String> nets = new ArrayList<>();
        answer.get("balances").forEach(balance ->
                nets.add(names.get(UUID.fromString(balance.get("personId").asText())) + ":" + balance.get("netMinor").asLong()));
        return nets;
    }

    private List<String> transfers(JsonNode list) {
        List<String> transfers = new ArrayList<>();
        list.forEach(transfer -> transfers.add(names.get(UUID.fromString(transfer.get("fromPersonId").asText())) + ">"
                + names.get(UUID.fromString(transfer.get("toPersonId").asText())) + ":" + transfer.get("amountMinor").asLong()));
        return transfers;
    }

    @Test
    void theGoaTripHasTheBalancesAndTheTransfersOfTheContract() throws Exception {
        theTripHappens();

        JsonNode answer = balances(goa);

        assertThat(answer.fieldNames()).toIterable().containsExactly("currency", "balances", "simplified", "original");
        assertThat(answer.get("currency").asText()).isEqualTo("INR");
        assertThat(nets(answer)).containsExactly("Asha:524", "Ben:-524", "Chen:0");
        assertThat(transfers(answer.get("simplified"))).containsExactly("Ben>Asha:524");
        assertThat(transfers(answer.get("original"))).containsExactly("Ben>Chen:1333", "Chen>Asha:1333", "Asha>Ben:809");
        answer.get("simplified").forEach(transfer ->
                assertThat(transfer.fieldNames()).toIterable().containsExactly("fromPersonId", "toPersonId", "amountMinor"));
    }

    @Test
    void theBalancesAreTheOnesTheOtherScreensShow() throws Exception {
        theTripHappens();

        assertThat(json(mvc.perform(get(API + "/groups/" + goa).with(as(sub)))).get("myBalanceMinor").asLong())
                .as("the group screen").isEqualTo(524);
        Map<String, Long> insideTheGroup = new HashMap<>();
        balances(goa).get("balances").forEach(balance ->
                insideTheGroup.put(names.get(UUID.fromString(balance.get("personId").asText())), balance.get("netMinor").asLong()));
        Map<String, Long> acrossTheGroups = new HashMap<>();
        json(mvc.perform(get(API + "/people/balances").with(as(sub)))).get("people").forEach(person -> {
            String name = names.get(UUID.fromString(person.get("personId").asText()));
            if (name != null) {
                acrossTheGroups.put(name, person.get("byCurrency").get(0).get("netMinor").asLong());
            }
        });
        assertThat(insideTheGroup).isEqualTo(acrossTheGroups);
        assertThat(insideTheGroup.values().stream().mapToLong(Long::longValue).sum()).isZero();
    }

    @Test
    void aGroupWithoutExpensesHasZeroBalancesAndNothingToSettle() throws Exception {
        JsonNode answer = balances(goa);

        assertThat(nets(answer)).containsExactly("Asha:0", "Ben:0", "Chen:0");
        assertThat(answer.get("simplified")).isEmpty();
        assertThat(answer.get("original")).isEmpty();
    }

    @Test
    void aGroupThatPaidEverythingBackHasNothingToSettle() throws Exception {
        addExpense(sub, goa, expense("Dinner", 10_000, asha, "EQUAL", "2026-12-22", equally(asha, ben)));
        addSettlement(sub, goa, settlement(ben, asha, 5_000, "2026-12-25"));

        JsonNode answer = balances(goa);

        assertThat(nets(answer)).containsExactly("Asha:0", "Ben:0", "Chen:0");
        assertThat(answer.get("simplified")).isEmpty();
        assertThat(answer.get("original")).as("the payment cancels the debt").isEmpty();
    }

    @Test
    void aPaymentLargerThanTheDebtTurnsTheDebtAround() throws Exception {
        addExpense(sub, goa, expense("Dinner", 10_000, asha, "EQUAL", "2026-12-22", equally(asha, ben)));
        addSettlement(sub, goa, settlement(ben, asha, 7_000, "2026-12-25"));

        JsonNode answer = balances(goa);

        assertThat(nets(answer)).containsExactly("Asha:-2000", "Ben:2000", "Chen:0");
        assertThat(transfers(answer.get("simplified"))).containsExactly("Asha>Ben:2000");
        assertThat(transfers(answer.get("original"))).containsExactly("Asha>Ben:2000");
    }

    @Test
    void theBalancesAreComputedOnEveryReadSoADeletedExpenseChangesThem() throws Exception {
        UUID dinner = UUID.fromString(addExpense(sub, goa,
                expense("Dinner", 10_000, asha, "EQUAL", "2026-12-22", equally(asha, ben))).get("id").asText());
        assertThat(transfers(balances(goa).get("simplified"))).containsExactly("Ben>Asha:5000");

        mvc.perform(delete(API + "/groups/" + goa + "/expenses/" + dinner).with(as(sub))).andExpect(status().isNoContent());

        assertThat(balances(goa).get("simplified")).isEmpty();
    }

    @Test
    void anUnknownGroupIs404() throws Exception {
        mvc.perform(get(API + "/groups/" + UUID.randomUUID() + "/balances").with(as(sub)))
                .andExpect(status().isNotFound());
    }
}

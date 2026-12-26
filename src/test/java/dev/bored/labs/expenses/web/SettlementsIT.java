package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.settlement;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The payments between two members of a group: what is stored, the rules, paging and deletes. */
class SettlementsIT extends AbstractIntegrationTest {

    private static final String NOT_MEMBER = "Everyone named must be a member of the group.";

    private UUID sub;
    private UUID asha;
    private UUID ben;
    private UUID chen;
    private UUID goa;

    @BeforeEach
    void aGroupOfThreePeople() throws Exception {
        sub = UUID.randomUUID();
        asha = selfPerson(sub);
        ben = createPerson(sub, "Ben");
        chen = createPerson(sub, "Chen");
        goa = createGroup(sub, "Goa trip", "INR", ben, chen);
    }

    private ResultActions post(UUID group, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(API + "/groups/" + group + "/settlements").with(as(sub))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get(API + "/groups/" + goa + "/settlements" + query).with(as(sub)));
    }

    private UUID id(JsonNode settlement) {
        return UUID.fromString(settlement.get("id").asText());
    }

    private long count() {
        return jdbc.sql("SELECT count(*) FROM expenses.settlement WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single();
    }

    private void assertRefused(String name, ResultActions result, int status, String message) throws Exception {
        result.andExpect(status().is(status));
        assertThat(json(result).get("message").asText()).as(name).isEqualTo(message);
    }

    @Test
    void aPaymentIsRecordedWithTheShapeOfTheContractAndMovesTheBalances() throws Exception {
        addExpense(sub, goa, expense("Dinner", 10_000, asha, "EQUAL", "2026-12-22", equally(asha, ben)));

        JsonNode created = json(post(goa, settlement(ben, asha, 4_381, "2026-12-25")).andExpect(status().isCreated()));

        assertThat(created.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "fromPersonId", "toPersonId", "amountMinor", "date");
        assertThat(created.get("fromPersonId").asText()).isEqualTo(ben.toString());
        assertThat(created.get("toPersonId").asText()).isEqualTo(asha.toString());
        assertThat(created.get("amountMinor").asLong()).isEqualTo(4_381);
        assertThat(created.get("date").asText()).isEqualTo("2026-12-25");
        assertThat(count()).isEqualTo(1);
        assertThat(json(mvc.perform(get(API + "/groups/" + goa).with(as(sub)))).get("myBalanceMinor").asLong())
                .as("Asha lent 5000 and was paid back 4381").isEqualTo(5_000 - 4_381);
    }

    @Test
    void theRequestsThatBreakTheRulesAreRefusedAndStoreNothing() throws Exception {
        String date = "The date must be a real calendar date written YYYY-MM-DD, from 2000-01-01 to 2100-12-31.";
        UUID outsider = createPerson(sub, "Eve");

        assertRefused("the same person", post(goa, settlement(ben, ben, 100, "2026-12-25")), 400,
                "A payment needs two different people.");
        assertRefused("a payer outside the group", post(goa, settlement(outsider, ben, 100, "2026-12-25")), 400, NOT_MEMBER);
        assertRefused("a receiver outside the group", post(goa, settlement(ben, outsider, 100, "2026-12-25")), 400, NOT_MEMBER);
        assertRefused("an unknown person", post(goa, settlement(ben, UUID.randomUUID(), 100, "2026-12-25")), 404,
                "That person does not exist.");
        assertRefused("another account's person", post(goa, settlement(ben, createPerson(UUID.randomUUID(), "Stranger"), 100,
                "2026-12-25")), 404, "That person does not exist.");
        assertRefused("an unknown group", post(UUID.randomUUID(), settlement(ben, chen, 100, "2026-12-25")), 404,
                "That group does not exist.");
        assertRefused("a date with a time", post(goa, settlement(ben, chen, 100, "2026-12-25T10:00:00Z")), 400, date);
        assertRefused("a date after the window", post(goa, settlement(ben, chen, 100, "2101-01-01")), 400, date);
        for (String body : List.of(
                settlement(ben, chen, 0, "2026-12-25"),
                settlement(ben, chen, -5, "2026-12-25"),
                settlement(ben, chen, 100_000_000_001L, "2026-12-25"),
                "{\"fromPersonId\":\"" + ben + "\",\"toPersonId\":\"" + chen + "\",\"date\":\"2026-12-25\"}",
                "{\"fromPersonId\":\"" + ben + "\",\"amountMinor\":100,\"date\":\"2026-12-25\"}",
                "{\"toPersonId\":\"" + chen + "\",\"amountMinor\":100,\"date\":\"2026-12-25\"}",
                "{\"fromPersonId\":\"" + ben + "\",\"toPersonId\":\"" + chen + "\",\"amountMinor\":100}")) {
            post(goa, body).andExpect(status().isBadRequest());
        }
        assertThat(count()).isZero();
    }

    @Test
    void theListIsNewestFirstByDateThenByCreationAndPagesWithACursor() throws Exception {
        UUID first = id(addSettlement(sub, goa, settlement(ben, asha, 100, "2026-12-20")));
        UUID second = id(addSettlement(sub, goa, settlement(ben, asha, 200, "2026-12-22")));
        UUID third = id(addSettlement(sub, goa, settlement(chen, asha, 300, "2026-12-22")));
        UUID fourth = id(addSettlement(sub, goa, settlement(ben, chen, 400, "2026-12-21")));

        List<UUID> seen = new ArrayList<>();
        String before = null;
        int pages = 0;
        do {
            JsonNode page = json(list("?limit=3" + (before == null ? "" : "&before=" + before)).andExpect(status().isOk()));
            assertThat(page.fieldNames()).toIterable().containsExactlyInAnyOrder("items", "nextBefore");
            page.get("items").forEach(item -> seen.add(id(item)));
            before = page.get("nextBefore").isNull() ? null : page.get("nextBefore").asText();
            pages++;
        } while (before != null);

        assertThat(seen).containsExactly(third, second, fourth, first);
        assertThat(pages).isEqualTo(2);
    }

    @Test
    void aGroupWithoutPaymentsHasAnEmptyPageAnUnknownGroupIs404AndABadCursorIs400() throws Exception {
        JsonNode page = json(list("").andExpect(status().isOk()));

        assertThat(page.get("items")).isEmpty();
        assertThat(page.get("nextBefore").isNull()).isTrue();
        assertRefused("unknown group", mvc.perform(get(API + "/groups/" + UUID.randomUUID() + "/settlements").with(as(sub))),
                404, "That group does not exist.");
        assertRefused("bad cursor", list("?before=garbage"), 400, "That page cursor isn't valid.");
    }

    @Test
    void aDeletedPaymentIsGoneAndTheBalancesFollow() throws Exception {
        addExpense(sub, goa, expense("Dinner", 10_000, asha, "EQUAL", "2026-12-22", equally(asha, ben)));
        UUID payment = id(addSettlement(sub, goa, settlement(ben, asha, 5_000, "2026-12-25")));
        assertThat(myBalance()).as("settled up").isZero();

        mvc.perform(delete(API + "/groups/" + goa + "/settlements/" + payment).with(as(sub))).andExpect(status().isNoContent());

        assertThat(json(list("").andExpect(status().isOk())).get("items")).isEmpty();
        assertThat(myBalance()).as("without the payment Asha is owed her 5000 again").isEqualTo(5_000);
        assertRefused("again", mvc.perform(delete(API + "/groups/" + goa + "/settlements/" + payment).with(as(sub))), 404,
                "That settlement does not exist.");
    }

    @Test
    void aPaymentOfAnotherGroupIsNotDeletedThroughThisOne() throws Exception {
        UUID payment = id(addSettlement(sub, goa, settlement(ben, asha, 100, "2026-12-25")));
        UUID flat = createGroup(sub, "Flat", "INR");

        assertRefused("of another group", mvc.perform(delete(API + "/groups/" + flat + "/settlements/" + payment).with(as(sub))),
                404, "That settlement does not exist.");
        assertRefused("in an unknown group", mvc.perform(delete(API + "/groups/" + UUID.randomUUID() + "/settlements/" + payment)
                .with(as(sub))), 404, "That settlement does not exist.");

        assertThat(count()).isEqualTo(1);
    }

    private long myBalance() throws Exception {
        return json(mvc.perform(get(API + "/groups/" + goa).with(as(sub)))).get("myBalanceMinor").asLong();
    }
}

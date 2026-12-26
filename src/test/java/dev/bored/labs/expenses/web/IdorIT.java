package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.expenseUpdate;
import static dev.bored.labs.support.Bodies.settlement;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Two accounts, every request that takes an id: another account's id is answered exactly like an id that does not
 * exist, and nothing of the other account is ever listed or changed.
 */
class IdorIT extends AbstractIntegrationTest {

    private static final String BODY = "{\"name\":\"Hijacked\"}";
    private static final String GROUP_BODY = "{\"name\":\"Hijacked\",\"currency\":\"INR\",\"version\":0}";

    private UUID a;
    private UUID b;
    private UUID personOfA;
    private UUID personOfB;
    private UUID selfOfA;
    private UUID selfOfB;
    private UUID groupOfA;
    private UUID groupOfB;
    private UUID expenseOfA;
    private UUID settlementOfA;

    /** One request that takes an id of a person. */
    private record PersonCall(String name, Function<UUID, MockHttpServletRequestBuilder> request) {
    }

    /** One request that takes an id of a group. */
    private record GroupCall(String name, Function<UUID, MockHttpServletRequestBuilder> request) {
    }

    /** One request that takes the id of a group and the id of a person. */
    private record MemberCall(String name, BiFunction<UUID, UUID, MockHttpServletRequestBuilder> request) {
    }

    /** One request that takes the id of a group and the id of an expense or a payment of it. */
    private record ItemCall(String name, BiFunction<UUID, UUID, MockHttpServletRequestBuilder> request) {
    }

    private static List<PersonCall> personCalls() {
        return List.of(
                new PersonCall("PUT /people/{id}", id -> put(API + "/people/" + id)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY)),
                new PersonCall("DELETE /people/{id}", id -> delete(API + "/people/" + id)));
    }

    private static List<GroupCall> groupCalls() {
        return List.of(
                new GroupCall("GET /groups/{id}", id -> get(API + "/groups/" + id)),
                new GroupCall("GET /groups/{id}/balances", id -> get(API + "/groups/" + id + "/balances")),
                new GroupCall("PUT /groups/{id}", id -> put(API + "/groups/" + id)
                        .contentType(MediaType.APPLICATION_JSON).content(GROUP_BODY)),
                new GroupCall("DELETE /groups/{id}", id -> delete(API + "/groups/" + id)),
                new GroupCall("DELETE /groups/{id}?force=true", id -> delete(API + "/groups/" + id + "?force=true")));
    }

    private static List<MemberCall> memberCalls() {
        return List.of(
                new MemberCall("PUT /groups/{g}/members/{p}", (group, person) ->
                        put(API + "/groups/" + group + "/members/" + person)),
                new MemberCall("DELETE /groups/{g}/members/{p}", (group, person) ->
                        delete(API + "/groups/" + group + "/members/" + person)));
    }

    @BeforeEach
    void twoAccounts() throws Exception {
        a = UUID.randomUUID();
        b = UUID.randomUUID();
        personOfA = createPerson(a, "Asha's friend");
        personOfB = createPerson(b, "Ben's friend");
        groupOfA = createGroup(a, "Secret of A", "INR", personOfA);
        groupOfB = createGroup(b, "Plans of B", "USD", personOfB);
        selfOfA = selfPerson(a);
        selfOfB = selfPerson(b);
        expenseOfA = UUID.fromString(addExpense(a, groupOfA,
                expense("Secret dinner", 1_000, selfOfA, "EQUAL", "2026-12-22", equally(selfOfA, personOfA))).get("id").asText());
        settlementOfA = UUID.fromString(addSettlement(a, groupOfA,
                settlement(personOfA, selfOfA, 100, "2026-12-23")).get("id").asText());
    }

    /** The answer without what legitimately differs between two requests: the time and the path. */
    private JsonNode answer(UUID asking, MockHttpServletRequestBuilder request) throws Exception {
        JsonNode body = json(mvc.perform(request.with(as(asking))).andExpect(status().isNotFound()));
        ((ObjectNode) body).remove(List.of("timestamp", "path"));
        return body;
    }

    @Test
    void anotherAccountsPersonIsAnsweredExactlyLikeOneThatDoesNotExist() throws Exception {
        for (PersonCall call : personCalls()) {
            JsonNode foreign = answer(b, call.request().apply(personOfA));
            JsonNode unknown = answer(b, call.request().apply(UUID.randomUUID()));

            assertThat(foreign).as(call.name()).isEqualTo(unknown);
        }
    }

    @Test
    void theRealOwnerStillReachesItsPersonAndNothingOfItWasChangedByTheOthersAttempts() throws Exception {
        for (PersonCall call : personCalls()) {
            answer(b, call.request().apply(personOfA));
        }

        assertThat(json(mvc.perform(get(API + "/people").with(as(a)))).get("items").toString())
                .contains("Asha's friend").doesNotContain("Hijacked");
        mvc.perform(put(API + "/people/" + personOfA).with(as(a)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed by the owner\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void aListNeverContainsAnotherAccountsPeople() throws Exception {
        JsonNode listOfA = json(mvc.perform(get(API + "/people").with(as(a)))).get("items");
        JsonNode listOfB = json(mvc.perform(get(API + "/people").with(as(b)))).get("items");

        assertThat(listOfA.toString()).contains("Asha's friend").doesNotContain("Ben's friend");
        assertThat(listOfB.toString()).contains("Ben's friend").doesNotContain("Asha's friend");
        assertThat(ids(listOfA)).isNotEmpty().doesNotContainAnyElementsOf(ids(listOfB));
    }

    private static List<String> ids(JsonNode items) {
        List<String> ids = new ArrayList<>();
        items.forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    @Test
    void anAccountsOwnRecordIsItsOwn() throws Exception {
        UUID selfOfA = UUID.fromString(json(mvc.perform(get(API + "/me").with(as(a)))).get("selfPersonId").asText());

        answer(b, put(API + "/people/" + selfOfA).contentType(MediaType.APPLICATION_JSON).content(BODY));
        answer(b, delete(API + "/people/" + selfOfA));
    }

    @Test
    void anotherAccountsGroupIsAnsweredExactlyLikeOneThatDoesNotExist() throws Exception {
        for (GroupCall call : groupCalls()) {
            JsonNode foreign = answer(b, call.request().apply(groupOfA));
            JsonNode unknown = answer(b, call.request().apply(UUID.randomUUID()));

            assertThat(foreign).as(call.name()).isEqualTo(unknown);
        }
    }

    @Test
    void aMemberCallWithAnotherAccountsGroupOrPersonIsAnsweredExactlyLikeOneWithUnknownIds() throws Exception {
        for (MemberCall call : memberCalls()) {
            assertThat(answer(b, call.request().apply(groupOfA, personOfB)))
                    .as(call.name() + ": foreign group, own person")
                    .isEqualTo(answer(b, call.request().apply(UUID.randomUUID(), personOfB)));
            assertThat(answer(b, call.request().apply(groupOfA, personOfA)))
                    .as(call.name() + ": foreign group, foreign person")
                    .isEqualTo(answer(b, call.request().apply(UUID.randomUUID(), UUID.randomUUID())));
            assertThat(answer(b, call.request().apply(groupOfB, personOfA)))
                    .as(call.name() + ": own group, foreign person")
                    .isEqualTo(answer(b, call.request().apply(groupOfB, UUID.randomUUID())));
        }
    }

    @Test
    void aGroupCannotBeCreatedWithAnotherAccountsPerson() throws Exception {
        JsonNode foreign = answer(b, post(API + "/groups").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mine now\",\"currency\":\"INR\",\"memberIds\":[\"" + personOfA + "\"]}"));
        JsonNode unknown = answer(b, post(API + "/groups").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mine now\",\"currency\":\"INR\",\"memberIds\":[\"" + UUID.randomUUID() + "\"]}"));

        assertThat(foreign).isEqualTo(unknown);
        assertThat(json(mvc.perform(get(API + "/groups").with(as(b)))).get("items")).hasSize(1);
    }

    @Test
    void theOwnersGroupAndItsMembersAreUntouchedByTheOthersAttempts() throws Exception {
        for (GroupCall call : groupCalls()) {
            answer(b, call.request().apply(groupOfA));
        }
        for (MemberCall call : memberCalls()) {
            answer(b, call.request().apply(groupOfA, personOfB));
            answer(b, call.request().apply(groupOfA, personOfA));
        }

        JsonNode group = json(mvc.perform(get(API + "/groups/" + groupOfA).with(as(a))).andExpect(status().isOk()));
        assertThat(group.get("name").asText()).isEqualTo("Secret of A");
        assertThat(group.get("version").asLong()).isZero();
        assertThat(group.get("members")).hasSize(2);
    }

    @Test
    void theGroupListsTheOverviewAndTheBalancesNeverShowAnotherAccountsData() throws Exception {
        String groupsOfB = json(mvc.perform(get(API + "/groups").with(as(b)))).toString();
        String overviewOfB = json(mvc.perform(get(API + "/overview").with(as(b)))).toString();
        String balancesOfB = json(mvc.perform(get(API + "/people/balances").with(as(b)))).toString();

        assertThat(groupsOfB).contains("Plans of B").doesNotContain("Secret of A").doesNotContain(groupOfA.toString());
        assertThat(overviewOfB).contains("Plans of B").doesNotContain("Secret of A").doesNotContain(groupOfA.toString());
        assertThat(balancesOfB).doesNotContain(personOfA.toString());
        assertThat(json(mvc.perform(get(API + "/groups/" + groupOfB).with(as(b)))).toString())
                .doesNotContain(personOfA.toString());
    }

    private static final String DAY = "2026-12-22";

    /** What B sends to a group, with B's own people only, so that the only thing wrong is whose group it is. */
    private List<GroupCall> groupCallsOfMoney() {
        return List.of(
                new GroupCall("GET /groups/{g}/expenses", group -> get(API + "/groups/" + group + "/expenses")),
                new GroupCall("POST /groups/{g}/expenses", group -> post(API + "/groups/" + group + "/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expense("Hijacked", 100, selfOfB, "EQUAL", DAY, equally(selfOfB)))),
                new GroupCall("GET /groups/{g}/settlements", group -> get(API + "/groups/" + group + "/settlements")),
                new GroupCall("POST /groups/{g}/settlements", group -> post(API + "/groups/" + group + "/settlements")
                        .contentType(MediaType.APPLICATION_JSON).content(settlement(selfOfB, personOfB, 100, DAY))));
    }

    private List<ItemCall> itemCalls() {
        return List.of(
                new ItemCall("PUT /groups/{g}/expenses/{e}", (group, item) -> put(API + "/groups/" + group + "/expenses/" + item)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expenseUpdate(0, "Hijacked", 100, selfOfB, "EQUAL", DAY, equally(selfOfB)))),
                new ItemCall("DELETE /groups/{g}/expenses/{e}", (group, item) -> delete(API + "/groups/" + group + "/expenses/" + item)),
                new ItemCall("DELETE /groups/{g}/settlements/{s}", (group, item) ->
                        delete(API + "/groups/" + group + "/settlements/" + item)));
    }

    @Test
    void anotherAccountsExpensesAndPaymentsAreAnsweredExactlyLikeOnesThatDoNotExist() throws Exception {
        for (GroupCall call : groupCallsOfMoney()) {
            assertThat(answer(b, call.request().apply(groupOfA))).as(call.name())
                    .isEqualTo(answer(b, call.request().apply(UUID.randomUUID())));
        }
        for (ItemCall call : itemCalls()) {
            UUID itemOfA = call.name().contains("settlements") ? settlementOfA : expenseOfA;
            assertThat(answer(b, call.request().apply(groupOfA, itemOfA))).as(call.name() + ": foreign group and item")
                    .isEqualTo(answer(b, call.request().apply(UUID.randomUUID(), UUID.randomUUID())));
            assertThat(answer(b, call.request().apply(groupOfB, itemOfA))).as(call.name() + ": own group, foreign item")
                    .isEqualTo(answer(b, call.request().apply(groupOfB, UUID.randomUUID())));
        }
    }

    @Test
    void anExpenseOrAPaymentCannotNameAnotherAccountsPersonAndItIsAnsweredLikeAnUnknownOne() throws Exception {
        JsonNode expenseUnknown = answer(b, post(API + "/groups/" + groupOfB + "/expenses").contentType(MediaType.APPLICATION_JSON)
                .content(expense("Hijacked", 100, selfOfB, "EQUAL", DAY, equally(selfOfB, UUID.randomUUID()))));
        JsonNode expenseForeign = answer(b, post(API + "/groups/" + groupOfB + "/expenses").contentType(MediaType.APPLICATION_JSON)
                .content(expense("Hijacked", 100, selfOfB, "EQUAL", DAY, equally(selfOfB, personOfA))));
        JsonNode payerForeign = answer(b, post(API + "/groups/" + groupOfB + "/expenses").contentType(MediaType.APPLICATION_JSON)
                .content(expense("Hijacked", 100, selfOfA, "EQUAL", DAY, equally(selfOfB))));
        JsonNode paymentUnknown = answer(b, post(API + "/groups/" + groupOfB + "/settlements").contentType(MediaType.APPLICATION_JSON)
                .content(settlement(selfOfB, UUID.randomUUID(), 100, DAY)));
        JsonNode paymentForeign = answer(b, post(API + "/groups/" + groupOfB + "/settlements").contentType(MediaType.APPLICATION_JSON)
                .content(settlement(selfOfB, personOfA, 100, DAY)));

        assertThat(expenseForeign).isEqualTo(expenseUnknown);
        assertThat(payerForeign).isEqualTo(expenseUnknown);
        assertThat(paymentForeign).isEqualTo(paymentUnknown).isEqualTo(expenseUnknown);
    }

    @Test
    void theOwnersExpenseAndPaymentAreUntouchedByTheOthersAttemptsAndNeverListedForTheOther() throws Exception {
        for (GroupCall call : groupCallsOfMoney()) {
            answer(b, call.request().apply(groupOfA));
        }
        for (ItemCall call : itemCalls()) {
            answer(b, call.request().apply(groupOfA, call.name().contains("settlements") ? settlementOfA : expenseOfA));
        }

        JsonNode expenses = json(mvc.perform(get(API + "/groups/" + groupOfA + "/expenses").with(as(a))).andExpect(status().isOk()));
        assertThat(expenses.get("items")).hasSize(1);
        assertThat(expenses.get("items").get(0).get("id").asText()).isEqualTo(expenseOfA.toString());
        assertThat(expenses.get("items").get(0).get("description").asText()).isEqualTo("Secret dinner");
        assertThat(expenses.get("items").get(0).get("version").asLong()).isZero();
        assertThat(json(mvc.perform(get(API + "/groups/" + groupOfA + "/settlements").with(as(a)))).get("items")).hasSize(1);

        assertThat(json(mvc.perform(get(API + "/groups/" + groupOfB + "/expenses").with(as(b)))).get("items")).isEmpty();
        assertThat(json(mvc.perform(get(API + "/groups/" + groupOfB + "/settlements").with(as(b)))).get("items")).isEmpty();
    }
}

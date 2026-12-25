package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class GroupsIT extends AbstractIntegrationTest {

    private UUID sub;

    private static List<String> badCreateBodies() {
        String person = UUID.randomUUID().toString();
        return List.of(
                "{\"name\":\"\",\"currency\":\"INR\"}",
                "{\"name\":\"   \",\"currency\":\"INR\"}",
                "{\"name\":\"" + "x".repeat(61) + "\",\"currency\":\"INR\"}",
                "{\"name\":\"Go\\u0007a\",\"currency\":\"INR\"}",
                "{\"name\":null,\"currency\":\"INR\"}",
                "{\"currency\":\"INR\"}",
                "{\"name\":\"Goa\"}",
                "{\"name\":\"Goa\",\"currency\":\"inr\"}",
                "{\"name\":\"Goa\",\"currency\":\"ZZZ\"}",
                "{\"name\":\"Goa\",\"currency\":null}",
                "{\"name\":\"Goa\",\"currency\":\"INR\",\"memberIds\":[\"" + person + "\",\"" + person + "\"]}",
                "{\"name\":\"Goa\",\"currency\":\"INR\",\"memberIds\":[null]}",
                "{\"name\":\"Goa\",\"currency\":\"INR\",\"memberIds\":[\"not-a-uuid\"]}",
                "{\"name\":\"Goa\",\"currency\":\"INR\",\"memberIds\":[" + manyIds(30) + "]}",
                "not json",
                "");
    }

    private static List<String> badUpdateBodies() {
        return List.of(
                "{\"name\":\"Goa\",\"currency\":\"INR\"}",
                "{\"name\":\"Goa\",\"currency\":\"INR\",\"version\":-1}",
                "{\"name\":\"Goa\",\"currency\":\"INR\",\"version\":null}",
                "{\"name\":\"Goa\",\"currency\":\"INR\",\"version\":\"abc\"}",
                "{\"name\":\"\",\"currency\":\"INR\",\"version\":0}",
                "{\"currency\":\"INR\",\"version\":0}",
                "{\"name\":\"Goa\",\"currency\":\"inr\",\"version\":0}",
                "{\"name\":\"Goa\",\"currency\":\"ZZZ\",\"version\":0}",
                "{\"name\":\"Goa\",\"version\":0}",
                "not json");
    }

    private static String manyIds(int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add("\"" + UUID.randomUUID() + "\"");
        }
        return String.join(",", ids);
    }

    @BeforeEach
    void anAccount() {
        sub = UUID.randomUUID();
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions show(UUID group) throws Exception {
        return mvc.perform(get(API + "/groups/" + group).with(as(sub)));
    }

    private ResultActions update(UUID group, String body) throws Exception {
        return mvc.perform(put(API + "/groups/" + group).with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get(API + "/groups" + query).with(as(sub)));
    }

    private ResultActions destroy(UUID group, String query) throws Exception {
        return mvc.perform(delete(API + "/groups/" + group + query).with(as(sub)));
    }

    private ResultActions add(UUID group, UUID person) throws Exception {
        return mvc.perform(put(API + "/groups/" + group + "/members/" + person).with(as(sub)));
    }

    private ResultActions remove(UUID group, UUID person) throws Exception {
        return mvc.perform(delete(API + "/groups/" + group + "/members/" + person).with(as(sub)));
    }

    private UUID self() throws Exception {
        return UUID.fromString(json(mvc.perform(get(API + "/me").with(as(sub)))).get("selfPersonId").asText());
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM expenses." + table + " WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single();
    }

    private static List<String> memberIds(JsonNode group) {
        List<String> ids = new ArrayList<>();
        group.get("members").forEach(member -> ids.add(member.get("personId").asText()));
        return ids;
    }

    private static List<String> names(JsonNode items) {
        List<String> names = new ArrayList<>();
        items.forEach(item -> names.add(item.get("name").asText()));
        return names;
    }

    @Test
    void aNewGroupHasTheOwnPersonFirstThenTheListedPeopleAndStartsAtVersionZero() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID self = self();

        JsonNode group = json(create("{\"name\":\"  Goa trip \",\"currency\":\"INR\",\"memberIds\":[\"" + ben + "\"]}")
                .andExpect(status().isCreated()));

        assertThat(group.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "name", "currency", "memberCount", "myBalanceMinor", "version", "members");
        assertThat(group.get("name").asText()).isEqualTo("Goa trip");
        assertThat(group.get("currency").asText()).isEqualTo("INR");
        assertThat(group.get("memberCount").asInt()).isEqualTo(2);
        assertThat(group.get("myBalanceMinor").asLong()).isZero();
        assertThat(group.get("version").asLong()).isZero();
        assertThat(memberIds(group)).containsExactly(self.toString(), ben.toString());
        assertThat(names(group.get("members"))).containsExactly("You", "Ben");
        assertThat(group.get("members").get(0).fieldNames()).toIterable().containsExactlyInAnyOrder("personId", "name");
        assertThat(json(show(UUID.fromString(group.get("id").asText())))).isEqualTo(group);
    }

    @Test
    void theOwnPersonIsAlwaysAMemberExactlyOnceWhetherListedOrNot() throws Exception {
        UUID self = self();

        create("{\"name\":\"A\",\"currency\":\"INR\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCount").value(1));
        create("{\"name\":\"B\",\"currency\":\"INR\",\"memberIds\":[]}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCount").value(1));
        create("{\"name\":\"C\",\"currency\":\"INR\",\"memberIds\":[\"" + self + "\"]}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCount").value(1));

        assertThat(count("group_member")).isEqualTo(3);
    }

    @Test
    void aPersonWhoIsNotOneOfTheOwnersIsA404AndNothingIsCreated() throws Exception {
        UUID strangers = createPerson(UUID.randomUUID(), "Stranger");
        self();

        create("{\"name\":\"Goa\",\"currency\":\"INR\",\"memberIds\":[\"" + strangers + "\"]}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That person does not exist."));
        create("{\"name\":\"Goa\",\"currency\":\"INR\",\"memberIds\":[\"" + UUID.randomUUID() + "\"]}")
                .andExpect(status().isNotFound());

        assertThat(count("expense_group")).isZero();
    }

    @ParameterizedTest
    @MethodSource("badCreateBodies")
    void aBodyThatBreaksARuleIsA400AndNothingIsCreated(String body) throws Exception {
        self();

        create(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));

        assertThat(count("expense_group")).isZero();
    }

    @Test
    void theListIsNewestFirstAsSummariesAndPagedByLimitAndBefore() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        createGroup(sub, "One", "INR");
        createGroup(sub, "Two", "USD", ben);
        createGroup(sub, "Three", "EUR");

        JsonNode first = json(list("?limit=2").andExpect(status().isOk()));
        JsonNode second = json(list("?limit=2&before=" + first.get("nextBefore").asText()).andExpect(status().isOk()));

        assertThat(names(first.get("items"))).containsExactly("Three", "Two");
        assertThat(names(second.get("items"))).containsExactly("One");
        assertThat(second.has("nextBefore")).isTrue();
        assertThat(second.get("nextBefore").isNull()).isTrue();
        JsonNode two = first.get("items").get(1);
        assertThat(two.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "name", "currency", "memberCount", "myBalanceMinor");
        assertThat(two.get("memberCount").asInt()).isEqualTo(2);
        assertThat(two.get("currency").asText()).isEqualTo("USD");
        assertThat(json(list("?limit=0")).get("items")).hasSize(1);
        assertThat(json(list("?limit=500")).get("items")).hasSize(3);
        list("?before=garbage").andExpect(status().isBadRequest());
    }

    @Test
    void aNewAccountHasNoGroupsAndAskingDoesNotCreateALedger() throws Exception {
        list("").andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextBefore").value(nullValue()));

        assertThat(jdbc.sql("SELECT count(*) FROM expenses.ledger_owner WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isZero();
    }

    @Test
    void aGroupIsReadWithItsVersionAndMembersAndAnUnknownOneIsA404() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR", ben);

        show(group).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(group.toString()))
                .andExpect(jsonPath("$.members.length()").value(2));
        show(UUID.randomUUID()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That group does not exist."));
        mvc.perform(get(API + "/groups/not-an-id").with(as(sub))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("That id isn't valid."));
    }

    @Test
    void theOwnersBalanceInAGroupIsTheNetOfTheOwnPerson() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID chen = createPerson(sub, "Chen");
        UUID group = createGroup(sub, "Goa trip", "INR", ben, chen);
        fx.workedExample(sub, fx.internalId("expense_group", group), fx.selfOf(sub), fx.internalId("person", ben),
                fx.internalId("person", chen));

        show(group).andExpect(jsonPath("$.myBalanceMinor").value(5667));
        list("").andExpect(jsonPath("$.items[0].myBalanceMinor").value(5667));
    }

    @Test
    void anUpdateReplacesTheNameAndCurrencyAndRaisesTheVersionEachTime() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR", ben);

        update(group, "{\"name\":\"  Goa trip 2026 \",\"currency\":\"USD\",\"version\":0}").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(group.toString()))
                .andExpect(jsonPath("$.name").value("Goa trip 2026"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.memberCount").value(2));
        update(group, "{\"name\":\"Goa\",\"currency\":\"USD\",\"version\":1}").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));

        show(group).andExpect(jsonPath("$.name").value("Goa")).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void anUpdateThatChangesNothingKeepsTheVersion() throws Exception {
        UUID group = createGroup(sub, "Goa trip", "INR");

        update(group, "{\"name\":\"Goa trip\",\"currency\":\"INR\",\"version\":0}").andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void aStaleVersionIs409AndChangesNothing() throws Exception {
        UUID group = createGroup(sub, "Goa trip", "INR");
        update(group, "{\"name\":\"First\",\"currency\":\"INR\",\"version\":0}").andExpect(status().isOk());

        update(group, "{\"name\":\"Second\",\"currency\":\"INR\",\"version\":0}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This was changed after you read it. Reload and try again."));

        show(group).andExpect(jsonPath("$.name").value("First")).andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void theCurrencyIsLockedOnceTheGroupHasAnExpenseOrASettlementButTheNameIsNot() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID withExpense = createGroup(sub, "Dinners", "INR", ben);
        UUID withSettlement = createGroup(sub, "Rent", "INR", ben);
        long self = fx.selfOf(sub);
        long benId = fx.internalId("person", ben);
        fx.expense(sub, fx.internalId("expense_group", withExpense), self, 100);
        fx.settlement(sub, fx.internalId("expense_group", withSettlement), self, benId, 100);

        for (UUID group : List.of(withExpense, withSettlement)) {
            update(group, "{\"name\":\"Same\",\"currency\":\"USD\",\"version\":0}").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message")
                            .value("The currency cannot change because the group has expenses or settlements."));
            update(group, "{\"name\":\"Renamed\",\"currency\":\"INR\",\"version\":0}").andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Renamed"))
                    .andExpect(jsonPath("$.currency").value("INR"));
        }
    }

    @ParameterizedTest
    @MethodSource("badUpdateBodies")
    void anUpdateThatBreaksARuleIsA400AndChangesNothing(String body) throws Exception {
        UUID group = createGroup(sub, "Goa trip", "INR");

        update(group, body).andExpect(status().isBadRequest());

        show(group).andExpect(jsonPath("$.name").value("Goa trip")).andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void anUnknownGroupIsA404ForUpdateAndDelete() throws Exception {
        self();

        update(UUID.randomUUID(), "{\"name\":\"Goa\",\"currency\":\"INR\",\"version\":0}")
                .andExpect(status().isNotFound());
        destroy(UUID.randomUUID(), "").andExpect(status().isNotFound());
    }

    @Test
    void addingAndRemovingMembersDoesNotChangeTheVersion() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR");

        add(group, ben).andExpect(jsonPath("$.version").value(0));
        remove(group, ben).andExpect(status().isNoContent());

        show(group).andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void aGroupWithNothingOpenIsDeletedAndThePeopleInItAreNot() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR", ben);

        destroy(group, "").andExpect(status().isNoContent());

        show(group).andExpect(status().isNotFound());
        assertThat(count("person")).isEqualTo(2);
        assertThat(count("group_member")).isZero();
    }

    @Test
    void aGroupThatIsNotSettledUpIs409UntilItIsDeletedWithForce() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID chen = createPerson(sub, "Chen");
        UUID group = createGroup(sub, "Goa trip", "INR", ben, chen);
        fx.workedExample(sub, fx.internalId("expense_group", group), fx.selfOf(sub), fx.internalId("person", ben),
                fx.internalId("person", chen));
        fx.settlement(sub, fx.internalId("expense_group", group), fx.internalId("person", ben), fx.selfOf(sub), 50);

        String refusal = "The group is not settled up. Repeat with force=true to delete it anyway.";
        destroy(group, "").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(refusal));
        destroy(group, "?force=false").andExpect(status().isConflict());
        show(group).andExpect(status().isOk());

        destroy(group, "?force=true").andExpect(status().isNoContent());

        show(group).andExpect(status().isNotFound());
        assertThat(count("expense")).isZero();
        assertThat(count("expense_split")).isZero();
        assertThat(count("settlement")).isZero();
        assertThat(count("person")).isEqualTo(3);
    }

    @Test
    void aGroupWhereEveryNetIsZeroIsSettledUpEvenThoughItHasActivity() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR", ben);
        long g = fx.internalId("expense_group", group);
        long self = fx.selfOf(sub);
        long benId = fx.internalId("person", ben);
        long lunch = fx.expense(sub, g, self, 100);
        fx.split(sub, g, lunch, self, 40);
        fx.split(sub, g, lunch, benId, 60);
        destroy(group, "").andExpect(status().isConflict());

        fx.settlement(sub, g, benId, self, 60);

        destroy(group, "").andExpect(status().isNoContent());
        assertThat(count("expense")).isZero();
    }

    @Test
    void theForceParameterMustBeABoolean() throws Exception {
        UUID group = createGroup(sub, "Goa trip", "INR");

        destroy(group, "?force=maybe").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("That value isn't valid."));
        show(group).andExpect(status().isOk());
    }

    @Test
    void aMemberIsAddedAndAddingThemAgainChangesNothing() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR");

        JsonNode added = json(add(group, ben).andExpect(status().isOk()));
        JsonNode again = json(add(group, ben).andExpect(status().isOk()));

        assertThat(names(added.get("members"))).containsExactly("You", "Ben");
        assertThat(added.get("memberCount").asInt()).isEqualTo(2);
        assertThat(again).isEqualTo(added);
        assertThat(json(show(group))).isEqualTo(added);
        assertThat(count("group_member")).isEqualTo(2);
    }

    @Test
    void anUnknownGroupOrPersonIsA404WhenAddingAMember() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR");

        add(UUID.randomUUID(), ben).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That group does not exist."));
        add(group, UUID.randomUUID()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That person does not exist."));
    }

    @Test
    void aGroupHoldsAtMostThirtyMembers() throws Exception {
        UUID group = createGroup(sub, "Big", "INR");
        long g = fx.internalId("expense_group", group);
        for (int i = 1; i <= 28; i++) {
            fx.member(sub, g, fx.person(sub, "Friend " + i));
        }
        UUID thirtieth = createPerson(sub, "Thirtieth");
        UUID thirtyFirst = createPerson(sub, "Thirty-first");

        add(group, thirtieth).andExpect(status().isOk()).andExpect(jsonPath("$.memberCount").value(30));
        add(group, thirtyFirst).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The group already has 30 members."));
        add(group, thirtieth).andExpect(status().isOk());

        assertThat(count("group_member")).isEqualTo(30);
    }

    @Test
    void aMemberIsRemovedAndAPersonWhoIsNotAMemberIsA404() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR", ben);

        remove(group, ben).andExpect(status().isNoContent());

        assertThat(names(json(show(group)).get("members"))).containsExactly("You");
        remove(group, ben).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That person is not a member of this group."));
        remove(group, UUID.randomUUID()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That person does not exist."));
        remove(UUID.randomUUID(), ben).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That group does not exist."));
    }

    @Test
    void aMemberWithExpensesOrPaymentsInTheGroupCannotBeRemoved() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        UUID chen = createPerson(sub, "Chen");
        UUID dan = createPerson(sub, "Dan");
        UUID eve = createPerson(sub, "Eve");
        UUID group = createGroup(sub, "Goa trip", "INR", ben, chen, dan, eve);
        long g = fx.internalId("expense_group", group);
        long self = fx.selfOf(sub);
        long lunch = fx.expense(sub, g, fx.internalId("person", ben), 100);
        fx.split(sub, g, lunch, fx.internalId("person", ben), 50);
        fx.split(sub, g, lunch, fx.internalId("person", chen), 50);
        fx.settlement(sub, g, fx.internalId("person", dan), self, 10);
        String message = "The person still has expenses or payments in this group.";

        for (UUID busy : List.of(ben, chen, dan, self())) {
            remove(group, busy).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(message));
        }
        remove(group, eve).andExpect(status().isNoContent());

        assertThat(json(show(group)).get("memberCount").asInt()).isEqualTo(4);
    }

    @Test
    void theOwnPersonCanLeaveAGroupWithNoActivityAndThenHasABalanceOfZero() throws Exception {
        UUID group = createGroup(sub, "Solo", "INR");

        remove(group, self()).andExpect(status().isNoContent());

        show(group).andExpect(jsonPath("$.memberCount").value(0))
                .andExpect(jsonPath("$.myBalanceMinor").value(0))
                .andExpect(jsonPath("$.members").isEmpty());
        list("").andExpect(jsonPath("$.items[0].myBalanceMinor").value(0));
    }

    @Test
    void aBadIdInThePathOfAMemberCallIsA400() throws Exception {
        UUID group = createGroup(sub, "Goa trip", "INR");

        mvc.perform(put(API + "/groups/" + group + "/members/not-an-id").with(as(sub)))
                .andExpect(status().isBadRequest());
        mvc.perform(delete(API + "/groups/12/members/" + UUID.randomUUID()).with(as(sub)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void withoutATokenEverythingIs401() throws Exception {
        mvc.perform(get(API + "/groups")).andExpect(status().isUnauthorized());
        mvc.perform(post(API + "/groups").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Goa\",\"currency\":\"INR\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(API + "/groups/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
        mvc.perform(put(API + "/groups/" + UUID.randomUUID() + "/members/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(API + "/groups/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
    }
}

package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.settlement;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.bored.labs.support.AbstractIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** The limits of an account hold, also when several requests of the same account arrive at once. */
class LimitsIT extends AbstractIntegrationTest {

    private int statusOfCreatingAPerson(UUID sub) throws Exception {
        return mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"One more\"}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void anAccountOneBelowThePeopleLimitGetsExactlyOneMoreWhenFourRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        jdbc.sql("INSERT INTO expenses.person (owner_sub, name) SELECT :sub, 'Person ' || n FROM generate_series(1, 198) n")
                .param("sub", sub).update();
        assertThat(count("person", sub)).isEqualTo(199);

        List<Callable<Integer>> races = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            races.add(() -> statusOfCreatingAPerson(sub));
        }
        List<Integer> statuses = inParallel(races);
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(201, 409, 409, 409);
        assertThat(count("person", sub)).isEqualTo(200);
    }

    @Test
    void theRefusalAtThePeopleLimitSaysWhichLimit() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        jdbc.sql("INSERT INTO expenses.person (owner_sub, name) SELECT :sub, 'Person ' || n FROM generate_series(1, 199) n")
                .param("sub", sub).update();

        mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"One more\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The account already holds 200 people."));
        assertThat(count("person", sub)).isEqualTo(200);
    }

    @Test
    void aBodyOfExactlyTheLimitIsAcceptedAndOneByteMoreIsRefused() throws Exception {
        UUID sub = UUID.randomUUID();
        String head = "{\"name\":\"Ben\",\"padding\":\"";
        String tail = "\"}";
        String atTheLimit = head + "x".repeat(16_384 - head.length() - tail.length()) + tail;
        assertThat(atTheLimit.getBytes(StandardCharsets.UTF_8)).hasSize(16_384);

        mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(atTheLimit))
                .andExpect(status().isCreated());
        mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(atTheLimit + " "))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("The request is too large."));
        assertThat(count("person", sub)).isEqualTo(2);
    }

    private long count(String table, UUID sub) {
        return jdbc.sql("SELECT count(*) FROM expenses." + table + " WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single();
    }

    @Test
    void anAccountOneBelowTheGroupLimitGetsExactlyOneMoreWhenFourRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        jdbc.sql("INSERT INTO expenses.expense_group (owner_sub, name, currency) "
                        + "SELECT :sub, 'Group ' || n, 'INR' FROM generate_series(1, 49) n")
                .param("sub", sub).update();

        List<Callable<Integer>> races = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            races.add(() -> mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"One more\",\"currency\":\"INR\"}")).andReturn().getResponse().getStatus());
        }
        List<Integer> statuses = inParallel(races);
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(201, 409, 409, 409);
        assertThat(count("expense_group", sub)).isEqualTo(50);
        mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"One more\",\"currency\":\"INR\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The account already holds 50 groups."));
    }

    @Test
    void aGroupOneBelowTheMemberLimitGetsExactlyOneMoreWhenEightRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID group = createGroup(sub, "Big", "INR");
        long groupId = fx.internalId("expense_group", group);
        for (int i = 1; i <= 28; i++) {
            fx.member(sub, groupId, fx.person(sub, "Friend " + i));
        }
        List<Callable<Integer>> races = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            UUID person = createPerson(sub, "Newcomer " + i);
            races.add(() -> mvc.perform(put(API + "/groups/" + group + "/members/" + person).with(as(sub)))
                    .andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = inParallel(races);
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(200, 409, 409, 409, 409, 409, 409, 409);
        assertThat(count("group_member", sub)).isEqualTo(30);
    }

    @Test
    void aGroupCanBeCreatedWithTwentyNinePeopleBesidesTheOwner() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= 29; i++) {
            ids.add("\"" + fx.publicId("person", fx.person(sub, "Friend " + i)) + "\"");
        }

        mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Everyone\",\"currency\":\"INR\",\"memberIds\":[" + String.join(",", ids) + "]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCount").value(30));
        assertThat(count("group_member", sub)).isEqualTo(30);
    }

    /** Fills a group with expenses by SQL: the limits count rows, and an API call for each would take minutes. */
    private void insertExpenses(UUID sub, long group, int count) {
        jdbc.sql("""
                INSERT INTO expenses.expense (owner_sub, group_id, description, amount_minor, paid_by, split_type, expense_date)
                SELECT :sub, :group, 'Expense ' || n, 100, :payer, 'EQUAL', CURRENT_DATE FROM generate_series(1, :count) n""")
                .param("sub", sub).param("group", group).param("payer", fx.selfOf(sub)).param("count", count).update();
    }

    private long groupWithExpenses(UUID sub, String name, int expenses) {
        long group = fx.group(sub, name, "INR");
        fx.member(sub, group, fx.selfOf(sub));
        insertExpenses(sub, group, expenses);
        return group;
    }

    private List<Integer> fourRacing(Callable<Integer> request) throws Exception {
        List<Integer> statuses = inParallel(List.of(request, request, request, request));
        Collections.sort(statuses);
        return statuses;
    }

    private Callable<Integer> addingAnExpense(UUID sub, UUID group, UUID payer) {
        return () -> mvc.perform(post(API + "/groups/" + group + "/expenses").with(as(sub))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expense("One more", 100, payer, "EQUAL", "2026-12-22", equally(payer))))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void anAccountOneBelowTheExpenseLimitGetsExactlyOneMoreWhenFourRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID self = selfPerson(sub);
        for (int i = 0; i < 4; i++) {
            groupWithExpenses(sub, "Full " + i, 1_000);
        }
        groupWithExpenses(sub, "Almost full", 999);
        UUID race = createGroup(sub, "Race", "INR");

        List<Integer> statuses = fourRacing(addingAnExpense(sub, race, self));

        assertThat(statuses).containsExactly(201, 409, 409, 409);
        assertThat(count("expense", sub)).isEqualTo(5_000);
        mvc.perform(post(API + "/groups/" + race + "/expenses").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content(expense("One more", 100, self, "EQUAL", "2026-12-22", equally(self))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The account already holds 5000 expenses."));
    }

    @Test
    void aGroupOneBelowTheExpenseLimitGetsExactlyOneMoreWhenFourRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID self = selfPerson(sub);
        UUID group = createGroup(sub, "Almost full", "INR");
        insertExpenses(sub, fx.internalId("expense_group", group), 999);

        List<Integer> statuses = fourRacing(addingAnExpense(sub, group, self));

        assertThat(statuses).containsExactly(201, 409, 409, 409);
        assertThat(count("expense", sub)).isEqualTo(1_000);
        mvc.perform(post(API + "/groups/" + group + "/expenses").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content(expense("One more", 100, self, "EQUAL", "2026-12-22", equally(self))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The group already holds 1000 expenses."));
    }

    @Test
    void anAccountOneBelowThePaymentLimitGetsExactlyOneMoreWhenFourRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID self = selfPerson(sub);
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR", ben);
        jdbc.sql("""
                INSERT INTO expenses.settlement (owner_sub, group_id, from_person, to_person, amount_minor, settled_on)
                SELECT :sub, :group, :from, :to, 100, CURRENT_DATE FROM generate_series(1, 1999)""")
                .param("sub", sub).param("group", fx.internalId("expense_group", group))
                .param("from", fx.internalId("person", ben)).param("to", fx.selfOf(sub)).update();

        List<Integer> statuses = fourRacing(() -> mvc.perform(post(API + "/groups/" + group + "/settlements").with(as(sub))
                        .contentType(MediaType.APPLICATION_JSON).content(settlement(ben, self, 100, "2026-12-25")))
                .andReturn().getResponse().getStatus());

        assertThat(statuses).containsExactly(201, 409, 409, 409);
        assertThat(count("settlement", sub)).isEqualTo(2_000);
        mvc.perform(post(API + "/groups/" + group + "/settlements").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content(settlement(ben, self, 100, "2026-12-25")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The account already holds 2000 settlements."));
    }
}

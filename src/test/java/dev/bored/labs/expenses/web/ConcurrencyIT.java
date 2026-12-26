package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.expenseUpdate;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** First calls and the ledger lock. */
class ConcurrencyIT extends AbstractIntegrationTest {

    @Autowired
    private DataSource dataSource;

    private int statusOf(UUID sub, String method) throws Exception {
        ResultActions result = switch (method) {
            case "GET /me" -> mvc.perform(get(API + "/me").with(as(sub)));
            case "GET /people" -> mvc.perform(get(API + "/people").with(as(sub)));
            case "POST /people" -> mvc.perform(post(API + "/people").with(as(sub))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ben\"}"));
            case "POST /groups" -> mvc.perform(post(API + "/groups").with(as(sub))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Goa\",\"currency\":\"INR\"}"));
            case "PUT /me" -> mvc.perform(put(API + "/me").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"label\":\"Asha\",\"defaultCurrency\":\"INR\"}"));
            default -> throw new IllegalArgumentException(method);
        };
        return result.andReturn().getResponse().getStatus();
    }

    @Test
    void eightFirstCallsOfOneNewAccountAllSucceedAndLeaveOneLedgerWithOneOwnPerson() throws Exception {
        UUID sub = UUID.randomUUID();
        List<Callable<Integer>> calls = new ArrayList<>();
        for (String method : List.of("GET /me", "GET /me", "GET /people", "GET /people", "POST /people", "POST /people",
                "POST /groups", "PUT /me")) {
            calls.add(() -> statusOf(sub, method));
        }

        List<Integer> statuses = inParallel(calls);

        assertThat(statuses).allMatch(code -> code == 200 || code == 201);
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.ledger_owner WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.person WHERE owner_sub = :sub AND is_self").param("sub", sub)
                .query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.person WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isEqualTo(3);
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.expense_group WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void aWriteWaitsForTheLedgerLockThenGivesUpWithAConflictAndChangesNothing() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID ben = createPerson(sub, "Ben");

        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.execute("SELECT 1 FROM expenses.ledger_owner WHERE owner_sub = '" + sub + "' FOR UPDATE");
            }
            // Deleting a person needs no database lock on the owner's row, so it can only wait for the ledger lock the
            // write asks for first. An insert would wait anyway, on the foreign key to the owner.
            CompletableFuture<ResultActions> blocked = CompletableFuture.supplyAsync(() -> {
                try {
                    return mvc.perform(delete(API + "/people/" + ben).with(as(sub)));
                } catch (Exception e) {
                    throw new CompletionException(e);
                }
            });
            TimeUnit.MILLISECONDS.sleep(1_000);

            assertThat(blocked).as("the write waits for the lock instead of running").isNotDone();
            blocked.get(20, TimeUnit.SECONDS)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Another change is in progress. Try again."));
            holder.rollback();
        }

        assertThat(personCount(sub)).as("the refused write changed nothing").isEqualTo(2);
        mvc.perform(delete(API + "/people/" + ben).with(as(sub))).andExpect(status().isNoContent());
        assertThat(personCount(sub)).isEqualTo(1);
    }

    private long personCount(UUID sub) {
        return jdbc.sql("SELECT count(*) FROM expenses.person WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single();
    }

    @Test
    void creatingAnExpenseWaitsForTheLedgerLockThenGivesUpWithAConflictAndStoresNothing() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID self = selfPerson(sub);
        UUID group = createGroup(sub, "Goa trip", "INR");
        String body = expense("Dinner", 10_000, self, "EQUAL", "2026-12-22", equally(self));

        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.execute("SELECT 1 FROM expenses.ledger_owner WHERE owner_sub = '" + sub + "' FOR UPDATE");
            }
            CompletableFuture<ResultActions> blocked = CompletableFuture.supplyAsync(() -> {
                try {
                    return mvc.perform(post(API + "/groups/" + group + "/expenses").with(as(sub))
                            .contentType(MediaType.APPLICATION_JSON).content(body));
                } catch (Exception e) {
                    throw new CompletionException(e);
                }
            });
            TimeUnit.MILLISECONDS.sleep(1_000);

            assertThat(blocked).as("the write waits for the lock instead of running").isNotDone();
            blocked.get(20, TimeUnit.SECONDS)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Another change is in progress. Try again."));
            holder.rollback();
        }

        assertThat(expenseCount(sub)).as("the refused write stored nothing").isZero();
        addExpense(sub, group, body);
        assertThat(expenseCount(sub)).isEqualTo(1);
    }

    @Test
    void twoEditsOfTheSameVersionAtOnceGiveOneOkAndOneConflict() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID self = selfPerson(sub);
        UUID ben = createPerson(sub, "Ben");
        UUID group = createGroup(sub, "Goa trip", "INR", ben);
        UUID dinner = UUID.fromString(addExpense(sub, group,
                expense("Dinner", 10_000, self, "EQUAL", "2026-12-22", equally(self, ben))).get("id").asText());
        List<Callable<Integer>> edits = new ArrayList<>();
        for (String description : List.of("Lunch", "Brunch")) {
            edits.add(() -> mvc.perform(put(API + "/groups/" + group + "/expenses/" + dinner).with(as(sub))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(expenseUpdate(0, description, 9_000, self, "EQUAL", "2026-12-22", equally(self, ben))))
                    .andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = inParallel(edits);
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(200, 409);
        JsonNode stored = json(mvc.perform(get(API + "/groups/" + group + "/expenses").with(as(sub)))
                .andExpect(status().isOk())).get("items");
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).get("version").asLong()).isEqualTo(1);
        assertThat(stored.get(0).get("description").asText()).isIn("Lunch", "Brunch");
    }

    private long expenseCount(UUID sub) {
        return jdbc.sql("SELECT count(*) FROM expenses.expense WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single();
    }
}

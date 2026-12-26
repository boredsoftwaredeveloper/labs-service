package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.settlement;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Deleting everything an account owns: all of it, only the account's own, and a fresh start afterwards. */
class DeleteDataIT extends AbstractIntegrationTest {

    private static final List<String> TABLES = List.of("ledger_owner", "person", "expense_group", "group_member", "expense",
            "expense_split", "settlement");

    /** A ledger with a friend, a group, an expense with its splits and a payment; returns the owner's own person. */
    private UUID populate(UUID account) throws Exception {
        UUID self = selfPerson(account);
        UUID friend = createPerson(account, "Ben");
        UUID group = createGroup(account, "Goa trip", "INR", friend);
        addExpense(account, group, expense("Dinner", 10_001, self, "EQUAL", "2026-12-22", equally(self, friend)));
        addSettlement(account, group, settlement(friend, self, 500, "2026-12-25"));
        return self;
    }

    private long count(String table, UUID account) {
        return jdbc.sql("SELECT count(*) FROM expenses." + table + " WHERE owner_sub = :sub").param("sub", account)
                .query(Long.class).single();
    }

    @Test
    void everythingTheAccountOwnsIsDeletedAndNothingOfAnotherAccount() throws Exception {
        UUID mine = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        populate(mine);
        populate(theirs);
        List<Long> theirsBefore = TABLES.stream().map(table -> count(table, theirs)).toList();
        assertThat(TABLES.stream().map(table -> count(table, mine)).toList()).allMatch(count -> count > 0);

        mvc.perform(delete(API + "/data").with(as(mine))).andExpect(status().isNoContent());

        for (String table : TABLES) {
            assertThat(count(table, mine)).as(table).isZero();
        }
        assertThat(TABLES.stream().map(table -> count(table, theirs)).toList()).isEqualTo(theirsBefore);
    }

    @Test
    void theNextCallStartsAFreshEmptyLedger() throws Exception {
        UUID account = UUID.randomUUID();
        UUID oldSelf = populate(account);

        mvc.perform(delete(API + "/data").with(as(account))).andExpect(status().isNoContent());

        String newSelf = json(mvc.perform(get(API + "/me").with(as(account))).andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("You"))).get("selfPersonId").asText();
        assertThat(newSelf).as("a new own record, not the old one").isNotEqualTo(oldSelf.toString());
        assertThat(json(mvc.perform(get(API + "/people").with(as(account))).andExpect(status().isOk())).get("items")).hasSize(1);
        assertThat(json(mvc.perform(get(API + "/groups").with(as(account))).andExpect(status().isOk())).get("items")).isEmpty();
        assertThat(json(mvc.perform(get(API + "/activity").with(as(account))).andExpect(status().isOk())).get("items")).isEmpty();
        createPerson(account, "Chen");
        assertThat(count("person", account)).isEqualTo(2);
    }

    @Test
    void deletingTwiceOrOnAnAccountThatNeverCalledIsFineAndLeavesNoLedgerBehind() throws Exception {
        UUID account = UUID.randomUUID();
        populate(account);
        UUID newcomer = UUID.randomUUID();

        mvc.perform(delete(API + "/data").with(as(account))).andExpect(status().isNoContent());
        mvc.perform(delete(API + "/data").with(as(account))).andExpect(status().isNoContent());
        mvc.perform(delete(API + "/data").with(as(newcomer))).andExpect(status().isNoContent());

        assertThat(count("ledger_owner", account)).isZero();
        assertThat(count("ledger_owner", newcomer)).isZero();
    }

    @Test
    void aCallerWithoutASessionCannotDeleteAnything() throws Exception {
        UUID account = UUID.randomUUID();
        populate(account);

        mvc.perform(delete(API + "/data")).andExpect(status().isUnauthorized());

        assertThat(count("person", account)).isEqualTo(2);
    }
}

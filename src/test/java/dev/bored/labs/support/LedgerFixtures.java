package dev.bored.labs.support;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Direct SQL inserts for the tests. Expenses, splits and settlements have no endpoint yet, and the tests that need many
 * rows or a rule-breaking row cannot go through the API anyway. The numeric ids returned here are the internal ones.
 */
public class LedgerFixtures {

    private final JdbcClient jdbc;

    public LedgerFixtures(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A new account, with no people. */
    public UUID owner() {
        UUID sub = UUID.randomUUID();
        jdbc.sql("INSERT INTO expenses.ledger_owner (owner_sub) VALUES (:sub)").param("sub", sub).update();
        return sub;
    }

    public long person(UUID sub, String name) {
        return jdbc.sql("INSERT INTO expenses.person (owner_sub, name) VALUES (:sub, :name) RETURNING id")
                .param("sub", sub).param("name", name).query(Long.class).single();
    }

    public long self(UUID sub, String name) {
        return jdbc.sql("INSERT INTO expenses.person (owner_sub, name, is_self) VALUES (:sub, :name, TRUE) RETURNING id")
                .param("sub", sub).param("name", name).query(Long.class).single();
    }

    public long group(UUID sub, String name, String currency) {
        return jdbc.sql("INSERT INTO expenses.expense_group (owner_sub, name, currency) VALUES (:sub, :name, :currency) RETURNING id")
                .param("sub", sub).param("name", name).param("currency", currency).query(Long.class).single();
    }

    public void member(UUID sub, long group, long person) {
        jdbc.sql("INSERT INTO expenses.group_member (owner_sub, group_id, person_id) VALUES (:sub, :group, :person)")
                .param("sub", sub).param("group", group).param("person", person).update();
    }

    public long expense(UUID sub, long group, long paidBy, long amountMinor) {
        return jdbc.sql("""
                        INSERT INTO expenses.expense (owner_sub, group_id, description, amount_minor, paid_by, split_type, expense_date)
                        VALUES (:sub, :group, 'Test', :amount, :paidBy, 'EQUAL', CURRENT_DATE) RETURNING id""")
                .param("sub", sub).param("group", group).param("amount", amountMinor).param("paidBy", paidBy)
                .query(Long.class).single();
    }

    public void split(UUID sub, long group, long expense, long person, long owedMinor) {
        split(sub, group, expense, person, owedMinor, null, 0);
    }

    /** A split with the value that was sent for the person and the person's place in the list that was sent. */
    public void split(UUID sub, long group, long expense, long person, long owedMinor, Long value, int position) {
        jdbc.sql("""
                        INSERT INTO expenses.expense_split (owner_sub, group_id, expense_id, person_id, owed_minor, split_value, position)
                        VALUES (:sub, :group, :expense, :person, :owed, :value, :position)""")
                .param("sub", sub).param("group", group).param("expense", expense).param("person", person)
                .param("owed", owedMinor).param("value", value).param("position", position).update();
    }

    public long settlement(UUID sub, long group, long from, long to, long amountMinor) {
        return jdbc.sql("""
                        INSERT INTO expenses.settlement (owner_sub, group_id, from_person, to_person, amount_minor, settled_on)
                        VALUES (:sub, :group, :from, :to, :amount, CURRENT_DATE) RETURNING id""")
                .param("sub", sub).param("group", group).param("from", from).param("to", to).param("amount", amountMinor)
                .query(Long.class).single();
    }

    /** The public (UUID) id of a row, to call the API about it. */
    public UUID publicId(String table, long id) {
        return jdbc.sql("SELECT public_id FROM expenses." + table + " WHERE id = :id").param("id", id)
                .query(UUID.class).single();
    }

    /** The internal id of a row that the API showed by its public id. */
    public long internalId(String table, UUID publicId) {
        return jdbc.sql("SELECT id FROM expenses." + table + " WHERE public_id = :id").param("id", publicId)
                .query(Long.class).single();
    }

    /** The internal id of the owner's own person; the ledger has to exist already. */
    public long selfOf(UUID sub) {
        return jdbc.sql("SELECT id FROM expenses.person WHERE owner_sub = :sub AND is_self").param("sub", sub)
                .query(Long.class).single();
    }

    /**
     * The worked example of the contract's rounding: a dinner of 10001 paid by the first person and shared 3334, 3334
     * and 3333, then a scooter of 1000 paid by the second for the first. The nets are +5667, -2334 and -3333.
     */
    public void workedExample(UUID sub, long group, long first, long second, long third) {
        long dinner = expense(sub, group, first, 10_001);
        split(sub, group, dinner, first, 3_334);
        split(sub, group, dinner, second, 3_334);
        split(sub, group, dinner, third, 3_333);
        long scooter = expense(sub, group, second, 1_000);
        split(sub, group, scooter, first, 1_000);
        split(sub, group, scooter, second, 0);
        split(sub, group, scooter, third, 0);
    }
}

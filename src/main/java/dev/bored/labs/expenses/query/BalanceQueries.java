package dev.bored.labs.expenses.query;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The balances of the people and the checks that depend on them. Every statement is filtered by {@code owner_sub}. */
@Component
@RequiredArgsConstructor
public class BalanceQueries {

    private static final String PEOPLE_BALANCES_SQL = """
            SELECT p.public_id AS person_id, g.currency,
                   CAST(COALESCE(SUM(n.net_minor), 0) AS BIGINT) AS net_minor
            FROM expenses.person p
            LEFT JOIN expenses.group_member m ON m.owner_sub = p.owner_sub AND m.person_id = p.id
            LEFT JOIN expenses.expense_group g ON g.owner_sub = m.owner_sub AND g.id = m.group_id
            LEFT JOIN expenses.member_net n
                   ON n.owner_sub = m.owner_sub AND n.group_id = m.group_id AND n.person_id = m.person_id
            WHERE p.owner_sub = :sub
            GROUP BY p.id, p.public_id, g.currency
            ORDER BY p.id, g.currency""";

    private static final String OPEN_BALANCE_SQL = """
            SELECT EXISTS (SELECT 1 FROM expenses.member_net
                           WHERE owner_sub = :sub AND group_id = :groupId AND net_minor <> 0)""";

    private static final String MEMBER_ACTIVITY_SQL = """
            SELECT EXISTS (SELECT 1 FROM expenses.expense
                           WHERE owner_sub = :sub AND group_id = :groupId AND paid_by = :personId)
                OR EXISTS (SELECT 1 FROM expenses.expense_split
                           WHERE owner_sub = :sub AND group_id = :groupId AND person_id = :personId)
                OR EXISTS (SELECT 1 FROM expenses.settlement
                           WHERE owner_sub = :sub AND group_id = :groupId
                             AND (from_person = :personId OR to_person = :personId))""";

    private final JdbcClient jdbc;

    /**
     * One person's balance in one currency, summed over the groups of that currency the person is in.
     *
     * @param currency null for a person who is in no group
     */
    public record BalanceRow(UUID personId, String currency, long netMinor) {
    }

    /** Every person of the owner with a net balance per currency, oldest person first, zero balances included. */
    public List<BalanceRow> people(UUID sub) {
        return jdbc.sql(PEOPLE_BALANCES_SQL)
                .param("sub", sub)
                .query((rs, row) -> new BalanceRow(
                        rs.getObject("person_id", UUID.class), rs.getString("currency"), rs.getLong("net_minor")))
                .list();
    }

    /** True when somebody in the group is owed or owes something: the group is not settled up. */
    public boolean hasOpenBalance(UUID sub, long groupId) {
        return jdbc.sql(OPEN_BALANCE_SQL).param("sub", sub).param("groupId", groupId).query(Boolean.class).single();
    }

    /** True when the person paid or shares an expense of the group, or sent or received a payment in it. */
    public boolean hasActivity(UUID sub, long groupId, long personId) {
        return jdbc.sql(MEMBER_ACTIVITY_SQL).param("sub", sub).param("groupId", groupId).param("personId", personId)
                .query(Boolean.class).single();
    }
}

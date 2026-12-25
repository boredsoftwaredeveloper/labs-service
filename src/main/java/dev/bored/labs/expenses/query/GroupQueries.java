package dev.bored.labs.expenses.query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The reads behind the groups. Every statement is filtered by {@code owner_sub}, and the balance of a member always
 * comes from the {@code member_net} view, the one definition of who owes what.
 */
@Component
@RequiredArgsConstructor
public class GroupQueries {

    private static final String PAGE_SQL = """
            SELECT g.id, g.public_id, g.name, g.currency,
                   (SELECT count(*) FROM expenses.group_member m
                    WHERE m.owner_sub = :sub AND m.group_id = g.id) AS member_count,
                   COALESCE((SELECT n.net_minor FROM expenses.member_net n
                             WHERE n.owner_sub = :sub AND n.group_id = g.id
                               AND n.person_id = (SELECT p.id FROM expenses.person p
                                                  WHERE p.owner_sub = :sub AND p.is_self)), 0) AS my_balance_minor
            FROM expenses.expense_group g
            WHERE g.owner_sub = :sub AND g.id < :before
            ORDER BY g.id DESC
            LIMIT :limit""";

    private static final String GROUP_SQL = """
            SELECT id, public_id, name, currency, version
            FROM expenses.expense_group
            WHERE owner_sub = :sub AND public_id = :groupId""";

    private static final String MEMBERS_SQL = """
            SELECT p.id, p.public_id, p.name, p.is_self, COALESCE(n.net_minor, 0) AS net_minor
            FROM expenses.group_member m
            JOIN expenses.person p ON p.owner_sub = m.owner_sub AND p.id = m.person_id
            LEFT JOIN expenses.member_net n
                   ON n.owner_sub = m.owner_sub AND n.group_id = m.group_id AND n.person_id = m.person_id
            WHERE m.owner_sub = :sub AND m.group_id = :groupId
            ORDER BY p.id""";

    private static final String HAS_MONEY_SQL = """
            SELECT EXISTS (SELECT 1 FROM expenses.expense WHERE owner_sub = :sub AND group_id = :groupId)
                OR EXISTS (SELECT 1 FROM expenses.settlement WHERE owner_sub = :sub AND group_id = :groupId)""";

    private final JdbcClient jdbc;

    /**
     * A group as the list shows it.
     *
     * @param id             the internal id, used only to page
     * @param myBalanceMinor the net balance of the owner's own person in the group; 0 when it is not a member
     */
    public record GroupRow(long id, UUID publicId, String name, String currency, int memberCount, long myBalanceMinor) {
    }

    /**
     * A group's own columns.
     *
     * @param id      the internal id, to read what belongs to the group
     * @param version the optimistic-lock counter
     */
    public record GroupHead(long id, UUID publicId, String name, String currency, long version) {
    }

    /**
     * A member of a group with a balance.
     *
     * @param personId the internal id of the person, used to order and to compare
     * @param netMinor positive when the person is owed, negative when the person owes; 0 with no activity
     */
    public record MemberRow(long personId, UUID publicId, String name, boolean self, long netMinor) {
    }

    /** Up to {@code limit} groups with an id below {@code before}, newest first. */
    public List<GroupRow> page(UUID sub, long before, int limit) {
        return jdbc.sql(PAGE_SQL)
                .param("sub", sub)
                .param("before", before)
                .param("limit", limit)
                .query((rs, row) -> new GroupRow(
                        rs.getLong("id"), rs.getObject("public_id", UUID.class), rs.getString("name"),
                        rs.getString("currency"), rs.getInt("member_count"), rs.getLong("my_balance_minor")))
                .list();
    }

    /** The group, or empty when it does not exist or belongs to another account. */
    public Optional<GroupHead> group(UUID sub, UUID groupId) {
        return jdbc.sql(GROUP_SQL)
                .param("sub", sub)
                .param("groupId", groupId)
                .query((rs, row) -> new GroupHead(
                        rs.getLong("id"), rs.getObject("public_id", UUID.class), rs.getString("name"),
                        rs.getString("currency"), rs.getLong("version")))
                .optional();
    }

    /** The members of a group with their names and balances, oldest person first. */
    public List<MemberRow> members(UUID sub, long groupId) {
        return jdbc.sql(MEMBERS_SQL)
                .param("sub", sub)
                .param("groupId", groupId)
                .query((rs, row) -> new MemberRow(
                        rs.getLong("id"), rs.getObject("public_id", UUID.class), rs.getString("name"),
                        rs.getBoolean("is_self"), rs.getLong("net_minor")))
                .list();
    }

    /** True when the group has an expense or a settlement. */
    public boolean hasExpensesOrSettlements(UUID sub, long groupId) {
        return jdbc.sql(HAS_MONEY_SQL).param("sub", sub).param("groupId", groupId).query(Boolean.class).single();
    }
}

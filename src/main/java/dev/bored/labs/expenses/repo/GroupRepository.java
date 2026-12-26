package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.ExpenseGroup;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface GroupRepository extends Repository<ExpenseGroup, Long> {

    /**
     * A group as the list shows it.
     *
     * @param id             the internal id, used only to page
     * @param myBalanceMinor the net balance of the owner's own person in the group; 0 when it is not a member
     */
    record GroupRow(long id, UUID publicId, String name, String currency, long memberCount, long myBalanceMinor) {
    }

    Optional<ExpenseGroup> findByOwnerSubAndPublicId(UUID ownerSub, UUID publicId);

    /** Every group of the owner, oldest first. */
    List<ExpenseGroup> findAllByOwnerSubOrderByIdAsc(UUID ownerSub);

    long countByOwnerSub(UUID ownerSub);

    /**
     * One member of a group, as a write needs to know who is in it. A group without members has one row, with no person.
     *
     * @param groupId  the internal id of the group
     * @param personId the internal id of the member
     */
    record ContextRow(long groupId, Long personId, UUID personPublicId) {
    }

    /** The group, with one row for each of its members (oldest person first); empty when there is no such group. */
    @Query("""
            select new dev.bored.labs.expenses.repo.GroupRepository$ContextRow(g.id, p.id, p.publicId)
            from ExpenseGroup g
            left join GroupMember m on m.ownerSub = g.ownerSub and m.groupId = g.id
            left join Person p on p.ownerSub = m.ownerSub and p.id = m.personId
            where g.ownerSub = :ownerSub and g.publicId = :groupId
            order by p.id""")
    List<ContextRow> findContext(@Param("ownerSub") UUID ownerSub, @Param("groupId") UUID groupId);

    /**
     * One member of a group with the balance, and the group's currency. A group without members has one row, with no
     * person.
     *
     * @param groupId  the internal id of the group
     * @param personId the internal id of the member
     * @param netMinor positive when the member is owed, negative when the member owes; 0 with no activity
     */
    record BalanceRow(long groupId, String currency, Long personId, UUID personPublicId, long netMinor) {
    }

    /** The group with one row for each of its members and their balances (oldest person first); empty when there is no such group. */
    @Query("""
            select new dev.bored.labs.expenses.repo.GroupRepository$BalanceRow(g.id, g.currency, p.id, p.publicId,
                coalesce(n.netMinor, 0L))
            from ExpenseGroup g
            left join GroupMember m on m.ownerSub = g.ownerSub and m.groupId = g.id
            left join Person p on p.ownerSub = m.ownerSub and p.id = m.personId
            left join MemberNet n on n.ownerSub = m.ownerSub and n.groupId = m.groupId and n.personId = m.personId
            where g.ownerSub = :ownerSub and g.publicId = :groupId
            order by p.id""")
    List<BalanceRow> findBalances(@Param("ownerSub") UUID ownerSub, @Param("groupId") UUID groupId);

    /** Up to {@code limit} groups with an id below {@code before}, newest first. */
    @Query("""
            select new dev.bored.labs.expenses.repo.GroupRepository$GroupRow(g.id, g.publicId, g.name, g.currency,
                (select count(m) from GroupMember m where m.ownerSub = :ownerSub and m.groupId = g.id),
                coalesce((select n.netMinor from MemberNet n
                          where n.ownerSub = :ownerSub and n.groupId = g.id
                            and n.personId = (select me.id from Person me where me.ownerSub = :ownerSub and me.self = true)), 0L))
            from ExpenseGroup g
            where g.ownerSub = :ownerSub and g.id < :before
            order by g.id desc""")
    List<GroupRow> findPage(@Param("ownerSub") UUID ownerSub, @Param("before") long before, Limit limit);

    <S extends ExpenseGroup> S save(S group);

    /** The ids come from a sequence, so the rows are inserted in batches. */
    <S extends ExpenseGroup> Iterable<S> saveAll(Iterable<S> groups);

    /** Writes now, so the new {@code version} is known before the transaction ends. */
    <S extends ExpenseGroup> S saveAndFlush(S group);

    void delete(ExpenseGroup group);
}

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

    long countByOwnerSub(UUID ownerSub);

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

    /** Writes now, so the new {@code version} is known before the transaction ends. */
    <S extends ExpenseGroup> S saveAndFlush(S group);

    void delete(ExpenseGroup group);
}

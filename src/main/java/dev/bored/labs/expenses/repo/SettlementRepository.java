package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Settlement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface SettlementRepository extends Repository<Settlement, Long> {

    /**
     * A payment as the list shows it.
     *
     * @param id   the internal id, used only to page
     * @param from the public id of the person who paid
     * @param to   the public id of the person who received the payment
     */
    record SettlementRow(long id, UUID publicId, UUID from, UUID to, long amountMinor, LocalDate date, Instant createdAt) {
    }

    /** The settlement of this group of this account, or empty: another group's settlement is not found through this one. */
    Optional<Settlement> findByOwnerSubAndGroupIdAndPublicId(UUID ownerSub, Long groupId, UUID publicId);

    /** The settlement, found through the public id of its group: empty when either does not exist or is not the owner's. */
    @Query("""
            select s from Settlement s join ExpenseGroup g on g.ownerSub = s.ownerSub and g.id = s.groupId
            where s.ownerSub = :ownerSub and g.publicId = :groupId and s.publicId = :publicId""")
    Optional<Settlement> findInGroup(@Param("ownerSub") UUID ownerSub, @Param("groupId") UUID groupId, @Param("publicId") UUID publicId);

    /**
     * Up to {@code limit} payments of the group that come before a position, newest first: by date, then by the time
     * they were created, then by id.
     */
    @Query("""
            select new dev.bored.labs.expenses.repo.SettlementRepository$SettlementRow(s.id, s.publicId, f.publicId, t.publicId,
                s.amountMinor, s.settledOn, s.createdAt)
            from Settlement s
            join Person f on f.ownerSub = s.ownerSub and f.id = s.fromPerson
            join Person t on t.ownerSub = s.ownerSub and t.id = s.toPerson
            where s.ownerSub = :ownerSub and s.groupId = :groupId
              and (s.settledOn < :day
                   or (s.settledOn = :day and s.createdAt < :created)
                   or (s.settledOn = :day and s.createdAt = :created and s.id < :id))
            order by s.settledOn desc, s.createdAt desc, s.id desc""")
    List<SettlementRow> findPage(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId, @Param("day") LocalDate day,
                                 @Param("created") Instant created, @Param("id") long id, Limit limit);

    boolean existsByOwnerSubAndGroupId(UUID ownerSub, Long groupId);

    /** True when the person sent or received a payment of the group. */
    @Query("""
            select count(s) > 0 from Settlement s
            where s.ownerSub = :ownerSub and s.groupId = :groupId and (s.fromPerson = :personId or s.toPerson = :personId)""")
    boolean existsInvolving(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId, @Param("personId") long personId);

    <S extends Settlement> S save(S settlement);

    void delete(Settlement settlement);
}

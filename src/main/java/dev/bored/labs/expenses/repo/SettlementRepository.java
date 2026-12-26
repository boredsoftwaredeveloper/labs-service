package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Settlement;
import dev.bored.labs.expenses.logic.PairwiseDebts.Edge;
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

    /**
     * A payment as the activity feed shows it.
     *
     * @param id      the internal id, used only to page
     * @param groupId the public id of the group
     * @param fromId  the public id of the person who paid
     * @param toId    the public id of the person who received the payment
     */
    record FeedPayment(long id, UUID publicId, UUID groupId, String groupName, String currency, long amountMinor,
                       UUID fromId, String fromName, UUID toId, String toName, LocalDate date, Instant createdAt) {
    }

    /**
     * Up to {@code limit} payments of all the owner's groups that come before a position, newest first. The position is
     * a date, a time of creation and an id: a payment of the same date and time comes before it only when its id is
     * below {@code id}.
     */
    @Query("""
            select new dev.bored.labs.expenses.repo.SettlementRepository$FeedPayment(s.id, s.publicId, g.publicId, g.name,
                g.currency, s.amountMinor, f.publicId, f.name, t.publicId, t.name, s.settledOn, s.createdAt)
            from Settlement s
            join ExpenseGroup g on g.ownerSub = s.ownerSub and g.id = s.groupId
            join Person f on f.ownerSub = s.ownerSub and f.id = s.fromPerson
            join Person t on t.ownerSub = s.ownerSub and t.id = s.toPerson
            where s.ownerSub = :ownerSub
              and (s.settledOn < :day
                   or (s.settledOn = :day and s.createdAt < :created)
                   or (s.settledOn = :day and s.createdAt = :created and s.id < :id))
            order by s.settledOn desc, s.createdAt desc, s.id desc""")
    List<FeedPayment> findFeed(@Param("ownerSub") UUID ownerSub, @Param("day") LocalDate day,
                               @Param("created") Instant created, @Param("id") long id, Limit limit);

    /** The payments of the group as shrinking debts, grouped by pair: A paying B 100 is a debt of -100 of A to B. */
    @Query("""
            select new dev.bored.labs.expenses.logic.PairwiseDebts$Edge(s.fromPerson, s.toPerson, -sum(s.amountMinor))
            from Settlement s
            where s.ownerSub = :ownerSub and s.groupId = :groupId
            group by s.fromPerson, s.toPerson""")
    List<Edge> findPaymentEdges(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId);

    /**
     * A payment as an export carries it.
     *
     * @param groupId the internal id of the group, used only to sort the payments into groups
     * @param from    the public id of the person who paid
     * @param to      the public id of the person who received the payment
     */
    record ExportPayment(long groupId, UUID from, UUID to, long amountMinor, LocalDate date) {
    }

    /** All the owner's payments, oldest first: by group, date, time of creation and id, which an import keeps. */
    @Query("""
            select new dev.bored.labs.expenses.repo.SettlementRepository$ExportPayment(s.groupId, f.publicId, t.publicId,
                s.amountMinor, s.settledOn)
            from Settlement s
            join Person f on f.ownerSub = s.ownerSub and f.id = s.fromPerson
            join Person t on t.ownerSub = s.ownerSub and t.id = s.toPerson
            where s.ownerSub = :ownerSub
            order by s.groupId, s.settledOn, s.createdAt, s.id""")
    List<ExportPayment> findAllForExport(@Param("ownerSub") UUID ownerSub);

    boolean existsByOwnerSubAndGroupId(UUID ownerSub, Long groupId);

    /** True when the person sent or received a payment of the group. */
    @Query("""
            select count(s) > 0 from Settlement s
            where s.ownerSub = :ownerSub and s.groupId = :groupId and (s.fromPerson = :personId or s.toPerson = :personId)""")
    boolean existsInvolving(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId, @Param("personId") long personId);

    <S extends Settlement> S save(S settlement);

    /** The ids come from a sequence, so the rows are inserted in batches. */
    <S extends Settlement> Iterable<S> saveAll(Iterable<S> settlements);

    void delete(Settlement settlement);
}

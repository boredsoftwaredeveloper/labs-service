package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Expense;
import dev.bored.labs.expenses.domain.SplitType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ExpenseRepository extends Repository<Expense, Long> {

    /**
     * An expense as the list shows it.
     *
     * @param id     the internal id, used to read the splits and to page
     * @param paidBy the public id of the person who paid
     */
    record ExpenseRow(long id, UUID publicId, long version, String description, long amountMinor, UUID paidBy,
                      SplitType splitType, LocalDate date, Instant createdAt) {
    }

    /** The expense of this group of this account, or empty: another group's expense is not found through this one. */
    Optional<Expense> findByOwnerSubAndGroupIdAndPublicId(UUID ownerSub, Long groupId, UUID publicId);

    /** The expense, found through the public id of its group: empty when either does not exist or is not the owner's. */
    @Query("""
            select e from Expense e join ExpenseGroup g on g.ownerSub = e.ownerSub and g.id = e.groupId
            where e.ownerSub = :ownerSub and g.publicId = :groupId and e.publicId = :publicId""")
    Optional<Expense> findInGroup(@Param("ownerSub") UUID ownerSub, @Param("groupId") UUID groupId, @Param("publicId") UUID publicId);

    /**
     * Up to {@code limit} expenses of the group that come before a position, newest first: by date, then by the time
     * they were created, then by id.
     */
    @Query("""
            select new dev.bored.labs.expenses.repo.ExpenseRepository$ExpenseRow(e.id, e.publicId, e.version, e.description,
                e.amountMinor, p.publicId, e.splitType, e.expenseDate, e.createdAt)
            from Expense e join Person p on p.ownerSub = e.ownerSub and p.id = e.paidBy
            where e.ownerSub = :ownerSub and e.groupId = :groupId
              and (e.expenseDate < :day
                   or (e.expenseDate = :day and e.createdAt < :created)
                   or (e.expenseDate = :day and e.createdAt = :created and e.id < :id))
            order by e.expenseDate desc, e.createdAt desc, e.id desc""")
    List<ExpenseRow> findPage(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId, @Param("day") LocalDate day,
                              @Param("created") Instant created, @Param("id") long id, Limit limit);

    /**
     * An expense as the activity feed shows it.
     *
     * @param id         the internal id, used only to page
     * @param groupId    the public id of the group
     * @param payerId    the public id of the person who paid
     * @param ownerPaid  true when the owner's own person paid
     * @param ownerShare what the owner's own person owes of it, or null when the owner takes no part
     */
    record FeedExpense(long id, UUID publicId, UUID groupId, String groupName, String currency, String description,
                       long amountMinor, UUID payerId, String payerName, LocalDate date, Instant createdAt,
                       boolean ownerPaid, Long ownerShare) {
    }

    /**
     * Up to {@code limit} expenses of all the owner's groups that come before a position, newest first. The position is
     * a date, a time of creation and an id: an expense of the same date and time comes before it only when its id is
     * below {@code id}.
     */
    @Query("""
            select new dev.bored.labs.expenses.repo.ExpenseRepository$FeedExpense(e.id, e.publicId, g.publicId, g.name,
                g.currency, e.description, e.amountMinor, p.publicId, p.name, e.expenseDate, e.createdAt, p.self,
                mine.owedMinor)
            from Expense e
            join ExpenseGroup g on g.ownerSub = e.ownerSub and g.id = e.groupId
            join Person p on p.ownerSub = e.ownerSub and p.id = e.paidBy
            left join Person me on me.ownerSub = e.ownerSub and me.self = true
            left join ExpenseSplit mine on mine.ownerSub = e.ownerSub and mine.expenseId = e.id and mine.personId = me.id
            where e.ownerSub = :ownerSub
              and (e.expenseDate < :day
                   or (e.expenseDate = :day and e.createdAt < :created)
                   or (e.expenseDate = :day and e.createdAt = :created and e.id < :id))
            order by e.expenseDate desc, e.createdAt desc, e.id desc""")
    List<FeedExpense> findFeed(@Param("ownerSub") UUID ownerSub, @Param("day") LocalDate day,
                               @Param("created") Instant created, @Param("id") long id, Limit limit);

    /**
     * An expense as an export carries it.
     *
     * @param id      the internal id, used to match the splits
     * @param groupId the internal id of the group, used only to sort the expenses into groups
     * @param paidBy  the public id of the person who paid
     */
    record ExportExpense(long id, long groupId, String description, long amountMinor, UUID paidBy, SplitType splitType,
                         LocalDate date) {
    }

    /** All the owner's expenses, oldest first: by group, date, time of creation and id, which an import keeps. */
    @Query("""
            select new dev.bored.labs.expenses.repo.ExpenseRepository$ExportExpense(e.id, e.groupId, e.description,
                e.amountMinor, p.publicId, e.splitType, e.expenseDate)
            from Expense e join Person p on p.ownerSub = e.ownerSub and p.id = e.paidBy
            where e.ownerSub = :ownerSub
            order by e.groupId, e.expenseDate, e.createdAt, e.id""")
    List<ExportExpense> findAllForExport(@Param("ownerSub") UUID ownerSub);

    boolean existsByOwnerSubAndGroupId(UUID ownerSub, Long groupId);

    boolean existsByOwnerSubAndGroupIdAndPaidBy(UUID ownerSub, Long groupId, long paidBy);

    <S extends Expense> S save(S expense);

    /** The ids come from a sequence, so the rows are inserted in batches. */
    <S extends Expense> Iterable<S> saveAll(Iterable<S> expenses);

    /** The splits go with it: the database removes them. */
    void delete(Expense expense);
}

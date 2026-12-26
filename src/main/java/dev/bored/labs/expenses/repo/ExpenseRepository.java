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

    boolean existsByOwnerSubAndGroupId(UUID ownerSub, Long groupId);

    boolean existsByOwnerSubAndGroupIdAndPaidBy(UUID ownerSub, Long groupId, long paidBy);

    <S extends Expense> S save(S expense);

    /** The splits go with it: the database removes them. */
    void delete(Expense expense);
}

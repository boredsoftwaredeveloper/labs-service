package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.ExpenseSplit;
import dev.bored.labs.expenses.domain.ExpenseSplitId;
import dev.bored.labs.expenses.logic.PairwiseDebts.Edge;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface ExpenseSplitRepository extends Repository<ExpenseSplit, ExpenseSplitId> {

    /**
     * One participant of an expense as the list shows it.
     *
     * @param expenseId the internal id of the expense
     * @param personId  the public id of the person
     * @param value     the value that was sent, or null
     */
    record SplitRow(long expenseId, UUID personId, Long value, long owedMinor) {
    }

    List<ExpenseSplit> findAllByOwnerSubAndExpenseId(UUID ownerSub, Long expenseId);

    /** The participants of these expenses, in the order they were sent. */
    @Query("""
            select new dev.bored.labs.expenses.repo.ExpenseSplitRepository$SplitRow(s.expenseId, p.publicId, s.splitValue, s.owedMinor)
            from ExpenseSplit s join Person p on p.ownerSub = s.ownerSub and p.id = s.personId
            where s.ownerSub = :ownerSub and s.expenseId in :expenseIds
            order by s.expenseId, s.position""")
    List<SplitRow> findRows(@Param("ownerSub") UUID ownerSub, @Param("expenseIds") Collection<Long> expenseIds);

    /** The participants of all the owner's expenses, in the order they were sent. */
    @Query("""
            select new dev.bored.labs.expenses.repo.ExpenseSplitRepository$SplitRow(s.expenseId, p.publicId, s.splitValue, s.owedMinor)
            from ExpenseSplit s join Person p on p.ownerSub = s.ownerSub and p.id = s.personId
            where s.ownerSub = :ownerSub
            order by s.expenseId, s.position""")
    List<SplitRow> findAllRows(@Param("ownerSub") UUID ownerSub);

    /** What each member of the group owes each other member through the expenses the other paid, grouped by pair. */
    @Query("""
            select new dev.bored.labs.expenses.logic.PairwiseDebts$Edge(s.personId, e.paidBy, sum(s.owedMinor))
            from ExpenseSplit s join Expense e on e.ownerSub = s.ownerSub and e.id = s.expenseId
            where s.ownerSub = :ownerSub and e.groupId = :groupId and s.personId <> e.paidBy
            group by s.personId, e.paidBy""")
    List<Edge> findDebtEdges(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId);

    boolean existsByOwnerSubAndGroupIdAndPersonId(UUID ownerSub, Long groupId, Long personId);

    /** One batch for all of them: the splits have assigned keys. */
    <S extends ExpenseSplit> Iterable<S> saveAll(Iterable<S> splits);

    void delete(ExpenseSplit split);
}

package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Expense;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExpenseRepository extends JpaRepository<Expense, Long> {

    boolean existsByExpenseGroupId(Long groupId);

    void deleteByExpenseGroupId(Long groupId);

    @EntityGraph(attributePaths = {"paidBy", "createdBy", "splits", "splits.user"})
    List<Expense> findByExpenseGroupIdOrderByExpenseDateDescIdDesc(Long groupId);

    @EntityGraph(attributePaths = {"expenseGroup", "paidBy", "createdBy", "splits", "splits.user"})
    @Query("select e from Expense e where e.expenseGroup.id in :groupIds order by e.expenseDate desc, e.createdAt desc, e.id desc")
    List<Expense> findRecent(@Param("groupIds") Collection<Long> groupIds, Pageable page);

    /** For each (person, payer) pair: the total that person owes that payer across all expenses. Self-payments excluded. */
    @Query("""
            select new dev.bored.labs.expenses.repo.PairAmount(s.user.id, e.paidBy.id, sum(s.owedMinor))
            from ExpenseSplit s join s.expense e
            where e.expenseGroup.id = :groupId and s.user.id <> e.paidBy.id
            group by s.user.id, e.paidBy.id
            """)
    List<PairAmount> owedByPair(@Param("groupId") Long groupId);
}

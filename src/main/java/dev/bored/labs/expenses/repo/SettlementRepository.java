package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Settlement;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    boolean existsByExpenseGroupId(Long groupId);

    void deleteByExpenseGroupId(Long groupId);

    @EntityGraph(attributePaths = {"fromUser", "toUser"})
    List<Settlement> findByExpenseGroupIdOrderBySettledOnDescIdDesc(Long groupId);

    @EntityGraph(attributePaths = {"expenseGroup", "fromUser", "toUser", "createdBy"})
    @Query("select s from Settlement s where s.expenseGroup.id in :groupIds order by s.settledOn desc, s.createdAt desc, s.id desc")
    List<Settlement> findRecent(@Param("groupIds") Collection<Long> groupIds, Pageable page);

    /** For each (payer, receiver) pair: the total already paid. */
    @Query("""
            select new dev.bored.labs.expenses.repo.PairAmount(s.fromUser.id, s.toUser.id, sum(s.amountMinor))
            from Settlement s
            where s.expenseGroup.id = :groupId
            group by s.fromUser.id, s.toUser.id
            """)
    List<PairAmount> paidByPair(@Param("groupId") Long groupId);
}

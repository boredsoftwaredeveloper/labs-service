package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.ExpenseGroup;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupRepository extends JpaRepository<ExpenseGroup, Long> {

    @Query("select g from ExpenseGroup g join g.members m where m.id = :userId order by g.createdAt desc, g.id desc")
    List<ExpenseGroup> findAllForUser(@Param("userId") Long userId);

    @Query("select count(g) > 0 from ExpenseGroup g join g.members m where g.id = :groupId and m.id = :userId")
    boolean isMember(@Param("groupId") Long groupId, @Param("userId") Long userId);
}

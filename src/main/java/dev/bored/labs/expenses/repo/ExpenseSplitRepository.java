package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.ExpenseSplit;
import dev.bored.labs.expenses.domain.ExpenseSplitId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface ExpenseSplitRepository extends Repository<ExpenseSplit, ExpenseSplitId> {

    List<ExpenseSplit> findAllByOwnerSubAndExpenseId(UUID ownerSub, Long expenseId);

    boolean existsByOwnerSubAndGroupIdAndPersonId(UUID ownerSub, Long groupId, Long personId);

    /** One batch for all of them: the splits have assigned keys. */
    <S extends ExpenseSplit> Iterable<S> saveAll(Iterable<S> splits);

    void delete(ExpenseSplit split);
}

package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Expense;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface ExpenseRepository extends Repository<Expense, Long> {

    /** The expense of this group of this account, or empty: another group's expense is not found through this one. */
    Optional<Expense> findByOwnerSubAndGroupIdAndPublicId(UUID ownerSub, Long groupId, UUID publicId);

    boolean existsByOwnerSubAndGroupId(UUID ownerSub, Long groupId);

    boolean existsByOwnerSubAndGroupIdAndPaidBy(UUID ownerSub, Long groupId, long paidBy);

    <S extends Expense> S save(S expense);

    /** The splits go with it: the database removes them. */
    void delete(Expense expense);
}

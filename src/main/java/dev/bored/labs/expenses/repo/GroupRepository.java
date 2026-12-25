package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.ExpenseGroup;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface GroupRepository extends Repository<ExpenseGroup, Long> {

    Optional<ExpenseGroup> findByOwnerSubAndPublicId(UUID ownerSub, UUID publicId);

    long countByOwnerSub(UUID ownerSub);

    <S extends ExpenseGroup> S save(S group);

    /** Writes now, so the new {@code version} is known before the transaction ends. */
    <S extends ExpenseGroup> S saveAndFlush(S group);

    void delete(ExpenseGroup group);
}

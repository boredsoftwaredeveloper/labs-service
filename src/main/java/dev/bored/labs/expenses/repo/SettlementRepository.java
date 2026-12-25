package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Settlement;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface SettlementRepository extends Repository<Settlement, Long> {

    /** The settlement of this group of this account, or empty: another group's settlement is not found through this one. */
    Optional<Settlement> findByOwnerSubAndGroupIdAndPublicId(UUID ownerSub, Long groupId, UUID publicId);

    <S extends Settlement> S save(S settlement);

    void delete(Settlement settlement);
}

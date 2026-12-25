package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Settlement;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface SettlementRepository extends Repository<Settlement, Long> {

    /** The settlement of this group of this account, or empty: another group's settlement is not found through this one. */
    Optional<Settlement> findByOwnerSubAndGroupIdAndPublicId(UUID ownerSub, Long groupId, UUID publicId);

    boolean existsByOwnerSubAndGroupId(UUID ownerSub, Long groupId);

    /** True when the person sent or received a payment of the group. */
    @Query("""
            select count(s) > 0 from Settlement s
            where s.ownerSub = :ownerSub and s.groupId = :groupId and (s.fromPerson = :personId or s.toPerson = :personId)""")
    boolean existsInvolving(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId, @Param("personId") long personId);

    <S extends Settlement> S save(S settlement);

    void delete(Settlement settlement);
}

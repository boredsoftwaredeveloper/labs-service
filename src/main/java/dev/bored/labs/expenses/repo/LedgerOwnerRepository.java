package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.LedgerOwner;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

/**
 * The repositories of this feature extend {@link Repository} and declare only what they use: there is no unscoped
 * {@code findAll} or {@code findById}, and every query method takes the owner.
 */
public interface LedgerOwnerRepository extends Repository<LedgerOwner, UUID> {

    /**
     * Locks the account's row ({@code SELECT ... FOR UPDATE}), which serialises the writes of one account. An empty
     * result means the ledger has not been created yet.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LedgerOwner> findWithLockByOwnerSub(UUID ownerSub);

    <S extends LedgerOwner> S saveAndFlush(S owner);
}

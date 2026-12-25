package dev.bored.labs.expenses.service;

import dev.bored.labs.common.web.ConflictException;
import dev.bored.labs.expenses.domain.LedgerOwner;
import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository;
import dev.bored.labs.expenses.repo.PersonRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates an account's ledger on first use and serialises the writes of one account.
 *
 * <p>A write locks the account's {@code ledger_owner} row first ({@code SELECT ... FOR UPDATE}). That one statement is
 * both the existence check and the lock, so two requests of the same account cannot both pass a count limit. When the
 * row is missing the transaction ends, the ledger is created in a short transaction of its own, and the write runs once
 * more. Nothing here opens a transaction inside another one: that would hold two pooled connections for one request.</p>
 *
 * <p>Reads never lock. A read that finds no ledger creates it and looks again.</p>
 */
@Service
@RequiredArgsConstructor
public class LedgerOwners {

    private static final String TRY_AGAIN = "Please try again.";

    private final LedgerOwnerRepository owners;
    private final PersonRepository people;
    private final TransactionTemplate transactions;

    /** Ends the transaction of a write that found no ledger. It carries nothing and has no stack trace. */
    private static final class LedgerMissing extends RuntimeException {

        LedgerMissing() {
            super(null, null, false, false);
        }
    }

    /**
     * Runs {@code work} in a transaction that holds the account's lock. Reads of the work that go through
     * {@code JdbcClient} must come before its first entity change, which is not flushed before them.
     *
     * @throws ConflictException when the ledger could not be created either, because another request is at it
     */
    public <T> T write(UUID sub, Function<LedgerOwner, T> work) {
        try {
            return locked(sub, work);
        } catch (LedgerMissing missing) {
            provision(sub);
        }
        try {
            return locked(sub, work);
        } catch (LedgerMissing stillMissing) {
            throw new ConflictException(TRY_AGAIN);
        }
    }

    /** {@link #write} for work that returns nothing. */
    public void run(UUID sub, Consumer<LedgerOwner> work) {
        write(sub, owner -> {
            work.accept(owner);
            return null;
        });
    }

    /**
     * Runs a read that needs the ledger to exist. An empty answer means there is no ledger yet: it is created and the
     * read runs again.
     */
    public <T> T read(UUID sub, Supplier<Optional<T>> query) {
        Optional<T> found = query.get();
        if (found.isEmpty()) {
            provision(sub);
            found = query.get();
        }
        return found.orElseThrow(() -> new ConflictException(TRY_AGAIN));
    }

    private <T> T locked(UUID sub, Function<LedgerOwner, T> work) {
        return transactions.execute(status -> work.apply(
                owners.findWithLockByOwnerSub(sub).orElseThrow(LedgerMissing::new)));
    }

    private void provision(UUID sub) {
        try {
            transactions.executeWithoutResult(status -> {
                owners.saveAndFlush(new LedgerOwner(sub));
                people.save(Person.self(sub));
            });
        } catch (DataIntegrityViolationException concurrentFirstCall) {
            // another request of the same account created the ledger first: it is there now, the caller looks again
        }
    }
}

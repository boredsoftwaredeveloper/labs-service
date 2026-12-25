package dev.bored.labs.expenses.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.bored.labs.common.web.ConflictException;
import dev.bored.labs.expenses.domain.LedgerOwner;
import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository;
import dev.bored.labs.expenses.repo.PersonRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The two races of the first call of an account, which the integration tests can only hit by chance. */
class LedgerOwnersTest {

    private final LedgerOwnerRepository owners = mock(LedgerOwnerRepository.class);
    private final PersonRepository people = mock(PersonRepository.class);
    private final TransactionTemplate transactions = new TransactionTemplate(mock(PlatformTransactionManager.class));
    private final LedgerOwners ledger = new LedgerOwners(owners, people, transactions);
    private final UUID sub = UUID.randomUUID();

    @Test
    void aWriteOnAnExistingLedgerRunsOnceAndCreatesNothing() {
        LedgerOwner owner = new LedgerOwner(sub);
        when(owners.findWithLockByOwnerSub(sub)).thenReturn(Optional.of(owner));
        AtomicInteger runs = new AtomicInteger();

        String result = ledger.write(sub, found -> {
            assertThat(found).isSameAs(owner);
            runs.incrementAndGet();
            return "done";
        });

        assertThat(result).isEqualTo("done");
        assertThat(runs).hasValue(1);
        verify(owners, never()).saveAndFlush(any(LedgerOwner.class));
    }

    @Test
    void aWriteOnAMissingLedgerCreatesItAndThenRunsTheWorkOnce() {
        LedgerOwner owner = new LedgerOwner(sub);
        when(owners.findWithLockByOwnerSub(sub)).thenReturn(Optional.empty()).thenReturn(Optional.of(owner));
        AtomicInteger runs = new AtomicInteger();

        ledger.run(sub, found -> runs.incrementAndGet());

        assertThat(runs).hasValue(1);
        verify(owners).saveAndFlush(any(LedgerOwner.class));
        verify(people).save(any(Person.class));
    }

    @Test
    void aDuplicateKeyWhileCreatingTheLedgerMeansAnotherRequestDidItSoTheWriteGoesOn() {
        LedgerOwner owner = new LedgerOwner(sub);
        when(owners.findWithLockByOwnerSub(sub)).thenReturn(Optional.empty()).thenReturn(Optional.of(owner));
        when(owners.saveAndFlush(any(LedgerOwner.class))).thenThrow(new DataIntegrityViolationException("duplicate"));

        String result = ledger.write(sub, found -> "done");

        assertThat(result).isEqualTo("done");
    }

    @Test
    void aWriteThatStillFindsNoLedgerAfterCreatingItIsAConflictAndRunsNothing() {
        when(owners.findWithLockByOwnerSub(sub)).thenReturn(Optional.empty());
        AtomicInteger runs = new AtomicInteger();

        assertThatThrownBy(() -> ledger.run(sub, found -> runs.incrementAndGet()))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Please try again.");

        assertThat(runs).hasValue(0);
        verify(owners, times(2)).findWithLockByOwnerSub(sub);
    }

    @Test
    void aReadThatFindsNothingCreatesTheLedgerAndLooksAgain() {
        AtomicInteger looks = new AtomicInteger();

        String result = ledger.read(sub, () -> looks.incrementAndGet() == 1 ? Optional.empty() : Optional.of("found"));

        assertThat(result).isEqualTo("found");
        verify(owners).saveAndFlush(any(LedgerOwner.class));
    }

    @Test
    void aReadThatFindsNothingTheSecondTimeEitherIsAConflict() {
        assertThatThrownBy(() -> ledger.read(sub, Optional::empty))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Please try again.");
    }
}

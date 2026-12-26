package dev.bored.labs.expenses.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.domain.SplitType;
import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.ExpenseSplitRepository;
import dev.bored.labs.expenses.repo.GroupMemberRepository;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository;
import dev.bored.labs.expenses.repo.PersonRepository;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.web.DataDtos;
import dev.bored.labs.expenses.web.DataDtos.LedgerExport;
import dev.bored.labs.expenses.web.DataDtos.LedgerGroup;
import dev.bored.labs.expenses.web.DataDtos.LedgerPerson;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.SplitRequest;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * The limits a document can break by itself, which no request can reach: a body of 128 KB holds far fewer expenses than
 * the limit of one group. The service refuses them before it asks the ledger for anything.
 */
class LedgerDataServiceTest {

    private static final String OVER = "The document holds more than one account can hold.";

    private final LedgerOwners ledger = mock(LedgerOwners.class);
    private final LedgerDataService service = new LedgerDataService(ledger, mock(LedgerOwnerRepository.class),
            mock(PersonRepository.class), mock(GroupRepository.class), mock(GroupMemberRepository.class),
            mock(ExpenseRepository.class), mock(ExpenseSplitRepository.class), mock(SettlementRepository.class),
            new Limits(200, 50, 30, 5_000, 1_000, 2_000, 16_384, 131_072, new Limits.Guest(131_072, 15, 5, 15, 150, 75)));
    private final UUID sub = UUID.randomUUID();
    private final List<UUID> ids = IntStream.range(0, 200).mapToObj(i -> UUID.randomUUID()).toList();

    private List<LedgerPerson> people(int count) {
        return IntStream.range(0, count).mapToObj(i -> new LedgerPerson(ids.get(i), "Person " + i, i == 0, null, null)).toList();
    }

    private ExpenseRequest anExpense() {
        return new ExpenseRequest("Dinner", 100L, ids.get(0), SplitType.EQUAL, "2026-12-22",
                List.of(new SplitRequest(ids.get(0), null), new SplitRequest(ids.get(1), null)));
    }

    private SettlementRequest aPayment() {
        return new SettlementRequest(ids.get(1), ids.get(0), 5L, "2026-12-25");
    }

    private LedgerGroup group(int expenses, int payments) {
        return new LedgerGroup("Group", "INR", ids.subList(0, 30), Collections.nCopies(expenses, anExpense()),
                Collections.nCopies(payments, aPayment()));
    }

    private LedgerExport document(int people, List<LedgerGroup> groups) {
        return new LedgerExport(DataDtos.FORMAT, DataDtos.FORMAT_VERSION, null, people(people), groups);
    }

    private void assertRefusedBeforeTheLedger(LedgerExport document) {
        assertThatThrownBy(() -> service.importLedger(sub, document))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage(OVER);
        verifyNoInteractions(ledger);
    }

    @Test
    void moreExpensesInOneGroupThanAGroupCanHoldIsRefused() {
        assertRefusedBeforeTheLedger(document(30, List.of(group(1_001, 0))));
    }

    @Test
    void moreExpensesInTotalThanAnAccountCanHoldIsRefusedAlthoughEveryGroupIsWithinItsLimit() {
        List<LedgerGroup> groups = IntStream.range(0, 6).mapToObj(i -> group(i < 5 ? 1_000 : 1, 0)).toList();

        assertRefusedBeforeTheLedger(document(30, groups));
    }

    @Test
    void morePaymentsInTotalThanAnAccountCanHoldIsRefused() {
        List<LedgerGroup> groups = IntStream.range(0, 3).mapToObj(i -> group(0, 667)).toList();

        assertRefusedBeforeTheLedger(document(30, groups));
    }

    @Test
    void aDocumentExactlyAtEveryLimitGoesOnToTheLedger() {
        List<LedgerGroup> groups = IntStream.range(0, 50).mapToObj(i -> group(i < 5 ? 1_000 : 0, 40)).toList();

        service.importLedger(sub, document(200, groups));

        verify(ledger).write(eq(sub), any());
    }
}

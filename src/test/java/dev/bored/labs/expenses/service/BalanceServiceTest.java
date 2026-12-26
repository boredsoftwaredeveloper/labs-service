package dev.bored.labs.expenses.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.bored.labs.common.web.ConflictException;
import dev.bored.labs.expenses.logic.PairwiseDebts.Edge;
import dev.bored.labs.expenses.repo.ExpenseSplitRepository;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.GroupRepository.BalanceRow;
import dev.bored.labs.expenses.repo.SettlementRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the integration tests cannot make happen: the three reads of the balances disagreeing. */
class BalanceServiceTest {

    private static final String TRY_AGAIN = "The group changed while it was being read. Try again.";

    private final GroupRepository groups = mock(GroupRepository.class);
    private final ExpenseSplitRepository splits = mock(ExpenseSplitRepository.class);
    private final SettlementRepository settlements = mock(SettlementRepository.class);
    private final BalanceService service = new BalanceService(groups, splits, settlements);
    private final UUID sub = UUID.randomUUID();
    private final UUID group = UUID.randomUUID();

    private void members(long... netsOfPeople) {
        BalanceRow[] rows = new BalanceRow[netsOfPeople.length];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = new BalanceRow(7, "INR", 10L + i, UUID.randomUUID(), netsOfPeople[i]);
        }
        when(groups.findBalances(sub, group)).thenReturn(List.of(rows));
    }

    private void debts(List<Edge> expenseDebts, List<Edge> payments) {
        when(splits.findDebtEdges(sub, 7L)).thenReturn(expenseDebts);
        when(settlements.findPaymentEdges(sub, 7L)).thenReturn(payments);
    }

    @Test
    void debtsThatDoNotAddUpToTheBalancesAreRefusedInsteadOfAnsweredWithNumbersThatDoNotFit() {
        members(500, -500);
        debts(List.of(new Edge(11, 10, 300)), List.of());

        assertThatThrownBy(() -> service.balances(sub, group))
                .isInstanceOf(ConflictException.class)
                .hasMessage(TRY_AGAIN);
    }

    @Test
    void aDebtOfSomeoneWhoIsNotAMemberIsRefusedEvenWhenTheNetsAddUp() {
        members(0, 0);
        debts(List.of(new Edge(20, 21, 100), new Edge(21, 22, 100), new Edge(22, 20, 100)), List.of());

        assertThatThrownBy(() -> service.balances(sub, group))
                .isInstanceOf(ConflictException.class)
                .hasMessage(TRY_AGAIN);
    }
}

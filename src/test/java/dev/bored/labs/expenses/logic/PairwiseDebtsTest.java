package dev.bored.labs.expenses.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PairwiseDebtsTest {

    @Test
    void opposingDebtsBetweenTwoPeopleNetOff() {
        List<PairwiseDebts.Edge> edges = List.of(new PairwiseDebts.Edge(1, 2, 30), new PairwiseDebts.Edge(2, 1, 10));
        assertEquals(List.of(new Transfer(1, 2, 20)), PairwiseDebts.net(edges));
    }

    @Test
    void aPaymentReducesTheDebt() {
        // 1 owes 2 fifty; a recorded payment from 1 to 2 of fifty is modelled as a negative edge.
        List<PairwiseDebts.Edge> edges = List.of(new PairwiseDebts.Edge(1, 2, 50), new PairwiseDebts.Edge(1, 2, -50));
        assertTrue(PairwiseDebts.net(edges).isEmpty());
    }

    @Test
    void balancesSumToZero() {
        Map<Long, Long> net = PairwiseDebts.balances(List.of(
                new PairwiseDebts.Edge(1, 3, 40), new PairwiseDebts.Edge(2, 3, 60), new PairwiseDebts.Edge(3, 1, 5)));
        assertEquals(0, net.values().stream().mapToLong(Long::longValue).sum());
        assertEquals(95L, (long) net.get(3L));
    }
}

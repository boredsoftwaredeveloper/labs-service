package dev.bored.labs.expenses.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class DebtSimplifierTest {

    @Test
    void chainCollapsesToOnePayment() {
        // A owes B 10, B owes C 10: B is in the middle and ends up square, so A just pays C.
        Map<Long, Long> net = Map.of(1L, -10L, 2L, 0L, 3L, 10L);
        assertEquals(List.of(new Transfer(1, 3, 10)), DebtSimplifier.simplify(net));
    }

    @Test
    void circularDebtCancelsOut() {
        List<PairwiseDebts.Edge> edges = List.of(
                new PairwiseDebts.Edge(1, 2, 10), new PairwiseDebts.Edge(2, 3, 10), new PairwiseDebts.Edge(3, 1, 10));
        assertTrue(DebtSimplifier.simplify(PairwiseDebts.balances(edges)).isEmpty());
    }

    @Test
    void findsIndependentSubgroupsThatGreedyWouldMerge() {
        // Hidden inside this group are two zero-sum sub-groups: {+4, -4} and {+3, +3, -6}.
        // A plain greedy pass needs 4 payments; settling each sub-group separately needs only 1 + 2.
        Map<Long, Long> net = Map.of(1L, 4L, 2L, 3L, 3L, 3L, 4L, -6L, 5L, -4L);
        List<Transfer> result = DebtSimplifier.simplify(net);
        assertEquals(3, result.size());
        assertSettles(net, result);
    }

    @Test
    void emptyAndAllZeroNeedNoPayments() {
        assertTrue(DebtSimplifier.simplify(Map.of()).isEmpty());
        assertTrue(DebtSimplifier.simplify(Map.of(1L, 0L, 2L, 0L)).isEmpty());
    }

    @Test
    void randomGroupsAreSettledWithTheTrueMinimum() {
        Random rnd = new Random(42);
        for (int round = 0; round < 400; round++) {
            int people = 2 + rnd.nextInt(6); // brute force below is exponential, keep this small
            List<PairwiseDebts.Edge> edges = new ArrayList<>();
            int expenses = 1 + rnd.nextInt(12);
            for (int i = 0; i < expenses; i++) {
                long debtor = 1 + rnd.nextInt(people);
                long creditor = 1 + rnd.nextInt(people);
                edges.add(new PairwiseDebts.Edge(debtor, creditor, 1 + rnd.nextInt(5000)));
            }
            Map<Long, Long> net = PairwiseDebts.balances(edges);
            List<Transfer> result = DebtSimplifier.simplify(net);

            assertSettles(net, result);
            int nonZero = (int) net.values().stream().filter(v -> v != 0).count();
            assertTrue(result.size() <= Math.max(0, nonZero - 1), "never more than n-1 payments");
            assertEquals(bruteForceMinimum(new ArrayList<>(net.values())), result.size(), "must be the true minimum");
        }
    }

    @Test
    void largeGroupsFallBackToGreedyAndStillSettle() {
        Random rnd = new Random(7);
        Map<Long, Long> net = new HashMap<>();
        long sum = 0;
        for (long id = 1; id <= 40; id++) {
            long v = rnd.nextInt(20000) - 10000;
            net.put(id, v);
            sum += v;
        }
        net.merge(1L, -sum, Long::sum);
        List<Transfer> result = DebtSimplifier.simplify(net);
        assertSettles(net, result);
        assertTrue(result.size() <= 39);
    }

    @Test
    void refusesBalancesThatDoNotSumToZero() {
        try {
            DebtSimplifier.simplify(Map.of(1L, 10L, 2L, -9L));
            throw new AssertionError("expected IllegalStateException");
        } catch (IllegalStateException expected) {
            // fine
        }
    }

    private static void assertSettles(Map<Long, Long> net, List<Transfer> transfers) {
        Map<Long, Long> after = new HashMap<>(net);
        for (Transfer t : transfers) {
            assertTrue(t.amountMinor() > 0, "no zero or negative payments");
            after.merge(t.from(), t.amountMinor(), Long::sum); // paying clears a debt
            after.merge(t.to(), -t.amountMinor(), Long::sum);  // receiving clears a credit
        }
        after.values().forEach(v -> assertEquals(0L, (long) v, "everyone ends at zero"));
    }

    /** Textbook exhaustive search ("optimal account balancing"): independent of the production algorithm. */
    private static int bruteForceMinimum(List<Long> balances) {
        List<Long> debts = new ArrayList<>();
        for (long b : balances) if (b != 0) debts.add(b);
        return search(debts, 0);
    }

    private static int search(List<Long> debts, int start) {
        while (start < debts.size() && debts.get(start) == 0) start++;
        if (start == debts.size()) return 0;
        int best = Integer.MAX_VALUE;
        for (int i = start + 1; i < debts.size(); i++) {
            if (debts.get(i) * debts.get(start) < 0) {
                debts.set(i, debts.get(i) + debts.get(start));
                best = Math.min(best, 1 + search(debts, start + 1));
                debts.set(i, debts.get(i) - debts.get(start));
            }
        }
        return best;
    }
}

package dev.bored.labs.expenses.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The "original" view: who owes whom if nothing is simplified. Debts between the same two people
 * are netted against each other (if A owes B 30 and B owes A 10, that is A owes B 20).
 */
public final class PairwiseDebts {

    /** "debtor owes creditor amountMinor". A negative amount means a payment that reduced the debt. */
    public record Edge(long debtor, long creditor, long amountMinor) {}

    private PairwiseDebts() {}

    public static List<Transfer> net(List<Edge> edges) {
        // Key is the ordered pair (low id, high id). Value is what the low id owes the high id.
        Map<List<Long>, Long> byPair = new HashMap<>();
        for (Edge e : edges) {
            if (e.debtor() == e.creditor()) continue;
            boolean lowOwes = e.debtor() < e.creditor();
            List<Long> key = List.of(Math.min(e.debtor(), e.creditor()), Math.max(e.debtor(), e.creditor()));
            byPair.merge(key, lowOwes ? e.amountMinor() : -e.amountMinor(), Long::sum);
        }
        List<Transfer> out = new ArrayList<>();
        byPair.forEach((pair, lowOwesHigh) -> {
            if (lowOwesHigh > 0) out.add(new Transfer(pair.get(0), pair.get(1), lowOwesHigh));
            else if (lowOwesHigh < 0) out.add(new Transfer(pair.get(1), pair.get(0), -lowOwesHigh));
        });
        out.sort(Comparator.comparingLong(Transfer::amountMinor).reversed()
                .thenComparingLong(Transfer::from).thenComparingLong(Transfer::to));
        return out;
    }

    /** Net balance per person implied by the edges. Positive: is owed. Negative: owes. */
    public static Map<Long, Long> balances(List<Edge> edges) {
        Map<Long, Long> net = new HashMap<>();
        for (Edge e : edges) {
            if (e.debtor() == e.creditor()) continue;
            net.merge(e.creditor(), e.amountMinor(), Long::sum);
            net.merge(e.debtor(), -e.amountMinor(), Long::sum);
        }
        return net;
    }
}

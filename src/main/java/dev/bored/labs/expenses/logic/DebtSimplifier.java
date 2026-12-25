package dev.bored.labs.expenses.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;

/**
 * Debt simplification: given each person's net balance, find as few payments as possible
 * that settle everyone.
 *
 * Finding the true minimum is NP-hard in general (it is a partition problem), so:
 *  - up to EXACT_LIMIT people with a non-zero balance, we find the real minimum. The minimum number of
 *    payments is (people - the most disjoint sub-groups that each net to zero), found with a bitmask DP;
 *    each such sub-group is then settled with (size - 1) payments.
 *  - beyond that we use the classic greedy (largest creditor with largest debtor), which needs at most
 *    (people - 1) payments and is optimal in the vast majority of real groups.
 *
 * Output is deterministic for a given input.
 */
public final class DebtSimplifier {

    static final int EXACT_LIMIT = 18;

    private DebtSimplifier() {}

    /** @param net userId to net balance in minor units. Positive: is owed. Negative: owes. Must sum to 0. */
    public static List<Transfer> simplify(Map<Long, Long> net) {
        long total = 0;
        TreeMap<Long, Long> nonZero = new TreeMap<>();
        for (Map.Entry<Long, Long> e : net.entrySet()) {
            total += e.getValue();
            if (e.getValue() != 0) nonZero.put(e.getKey(), e.getValue());
        }
        if (total != 0) {
            throw new IllegalStateException("Balances don't sum to zero (off by " + total + ")");
        }
        if (nonZero.isEmpty()) return List.of();

        List<long[]> people = new ArrayList<>(); // {userId, balance}
        nonZero.forEach((id, bal) -> people.add(new long[] {id, bal}));

        List<List<long[]>> groups = people.size() <= EXACT_LIMIT ? partitionIntoZeroSumGroups(people) : List.of(people);

        List<Transfer> result = new ArrayList<>();
        for (List<long[]> group : groups) {
            result.addAll(greedy(group));
        }
        return result;
    }

    /** Splits people into the maximum number of disjoint groups whose balances each sum to zero. */
    private static List<List<long[]>> partitionIntoZeroSumGroups(List<long[]> people) {
        int n = people.size();
        int full = (1 << n) - 1;
        long[] sum = new long[full + 1];
        for (int mask = 1; mask <= full; mask++) {
            int low = Integer.numberOfTrailingZeros(mask);
            sum[mask] = sum[mask & (mask - 1)] + people.get(low)[1];
        }
        // dp[mask]: most zero-sum prefixes achievable when ordering the people in mask.
        int[] dp = new int[full + 1];
        int[] last = new int[full + 1]; // which person is placed last for the best ordering
        for (int mask = 1; mask <= full; mask++) {
            int best = -1;
            int bestPerson = -1;
            for (int i = 0; i < n; i++) {
                if ((mask & (1 << i)) == 0) continue;
                int candidate = dp[mask ^ (1 << i)];
                if (candidate > best) {
                    best = candidate;
                    bestPerson = i;
                }
            }
            dp[mask] = best + (sum[mask] == 0 ? 1 : 0);
            last[mask] = bestPerson;
        }
        // Rebuild the ordering, then cut it wherever the running total returns to zero.
        int[] order = new int[n];
        int mask = full;
        for (int pos = n - 1; pos >= 0; pos--) {
            order[pos] = last[mask];
            mask ^= 1 << last[mask];
        }
        List<List<long[]>> groups = new ArrayList<>();
        List<long[]> current = new ArrayList<>();
        long running = 0;
        for (int idx : order) {
            current.add(people.get(idx));
            running += people.get(idx)[1];
            if (running == 0) {
                groups.add(current);
                current = new ArrayList<>();
            }
        }
        return groups;
    }

    /** Pairs the biggest remaining creditor with the biggest remaining debtor until everyone is square. */
    private static List<Transfer> greedy(List<long[]> group) {
        Comparator<long[]> biggestFirst = Comparator.<long[]>comparingLong(p -> -p[1]).thenComparingLong(p -> p[0]);
        PriorityQueue<long[]> creditors = new PriorityQueue<>(biggestFirst);
        PriorityQueue<long[]> debtors = new PriorityQueue<>(biggestFirst);
        for (long[] p : group) {
            if (p[1] > 0) creditors.add(new long[] {p[0], p[1]});
            else if (p[1] < 0) debtors.add(new long[] {p[0], -p[1]});
        }
        List<Transfer> out = new ArrayList<>();
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            long[] c = creditors.poll();
            long[] d = debtors.poll();
            long amount = Math.min(c[1], d[1]);
            out.add(new Transfer(d[0], c[0], amount));
            c[1] -= amount;
            d[1] -= amount;
            if (c[1] > 0) creditors.add(c);
            if (d[1] > 0) debtors.add(d);
        }
        return out;
    }
}

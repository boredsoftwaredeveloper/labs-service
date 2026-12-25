package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;

import dev.bored.labs.expenses.domain.SplitType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Turns "this expense, split this way" into an exact amount owed per participant. */
public final class SplitCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private SplitCalculator() {}

    /**
     * @param values one entry per participant, in participant order. Ignored for EQUAL; the amount
     *               for EXACT, the percentage for PERCENT, the share count for SHARES.
     * @return minor units owed by each participant, in the same order. Always sums to totalMinor.
     */
    public static long[] compute(SplitType type, long totalMinor, List<BigDecimal> values, String currency) {
        int n = values.size();
        if (n == 0) {
            throw new InvalidRequestException("Choose at least one person to split with.");
        }
        switch (type) {
            case EQUAL:
                return allocate(totalMinor, java.util.Collections.nCopies(n, BigDecimal.ONE));
            case SHARES:
                requireNonNegative(values, "Shares");
                return allocate(totalMinor, values);
            case PERCENT: {
                requireNonNegative(values, "Percentages");
                BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                if (sum.compareTo(HUNDRED) != 0) {
                    throw new InvalidRequestException(
                            "Percentages add up to " + sum.stripTrailingZeros().toPlainString() + "%. They need to total 100%.");
                }
                return allocate(totalMinor, values);
            }
            case EXACT: {
                requireNonNegative(values, "Amounts");
                long[] parts = new long[n];
                long sum = 0;
                for (int i = 0; i < n; i++) {
                    parts[i] = Money.toMinor(values.get(i), currency);
                    sum += parts[i];
                }
                if (sum != totalMinor) {
                    BigDecimal diff = Money.fromMinor(Math.abs(totalMinor - sum), currency);
                    throw new InvalidRequestException(sum < totalMinor
                            ? diff.toPlainString() + " " + currency + " is still unassigned."
                            : "The amounts are " + diff.toPlainString() + " " + currency + " over the total.");
                }
                return parts;
            }
            default:
                throw new IllegalStateException("Unhandled split type " + type);
        }
    }

    /**
     * Largest-remainder allocation: each person gets the floor of their exact share, then the leftover
     * minor units go to those with the biggest fractional remainders (ties: earlier participant first).
     * Deterministic, never loses or invents a cent.
     */
    static long[] allocate(long totalMinor, List<BigDecimal> weights) {
        BigDecimal sum = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.signum() <= 0) {
            throw new InvalidRequestException("Give at least one person a share greater than zero.");
        }
        int n = weights.size();
        long[] parts = new long[n];
        BigDecimal[] fractions = new BigDecimal[n];
        BigDecimal total = BigDecimal.valueOf(totalMinor);
        long allocated = 0;
        for (int i = 0; i < n; i++) {
            BigDecimal exact = total.multiply(weights.get(i)).divide(sum, 30, RoundingMode.DOWN);
            BigDecimal floor = exact.setScale(0, RoundingMode.DOWN);
            parts[i] = floor.longValueExact();
            fractions[i] = exact.subtract(floor);
            allocated += parts[i];
        }
        long remainder = totalMinor - allocated;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        order.sort(Comparator.<Integer, BigDecimal>comparing(i -> fractions[i]).reversed().thenComparing(i -> i));
        for (int k = 0; remainder > 0 && k < n; k++, remainder--) {
            parts[order.get(k)]++;
        }
        return parts;
    }

    private static void requireNonNegative(List<BigDecimal> values, String what) {
        for (BigDecimal v : values) {
            if (v == null || v.signum() < 0) {
                throw new InvalidRequestException(what + " must be provided and can't be negative.");
            }
        }
    }
}

package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.domain.SplitType;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Turns "this amount, split this way" into the amount each participant owes, in whole minor units that always add up to
 * the amount. Everything is {@code long} arithmetic: the largest product, amount (1e11) times a weight (1e6), is 1e17,
 * which fits in 63 bits.
 *
 * <p>EXACT: the owed amount is the value. EQUAL, PERCENT and SHARES use largest-remainder rounding: with weights 1
 * (EQUAL), basis points (PERCENT) or share counts (SHARES) and W their sum, each participant gets
 * {@code floor(amount * weight / W)}, and the units still unassigned go one each to the participants with the largest
 * remainder {@code (amount * weight) mod W}, equal remainders in the order of the list.</p>
 *
 * <p>Every refusal is a 400 with a fixed sentence that never repeats what the caller sent.</p>
 */
public final class SplitCalculator {

    /** The basis points that PERCENT values add up to: 100%. */
    public static final long BASIS_POINTS = 10_000;

    /** The largest share count of one participant. */
    public static final long MAX_SHARES = 1_000_000;

    private static final String NO_PARTICIPANTS = "Choose at least one person to split with.";
    private static final String EQUAL_TAKES_NO_VALUES = "An equal split takes no values. Leave them out.";
    private static final String VALUE_MISSING = "Give every person a value for this kind of split.";
    private static final String EXACT_RANGE = "Each amount must be a whole number from 0 to 100000000000.";
    private static final String EXACT_TOTAL = "The amounts must add up to the amount of the expense.";
    private static final String PERCENT_RANGE = "Each percentage must be a whole number of basis points from 0 to 10000.";
    private static final String PERCENT_TOTAL = "The percentages must add up to 10000 basis points (100%).";
    private static final String SHARES_RANGE = "Each number of shares must be a whole number from 0 to 1000000.";
    private static final String SHARES_NONE = "At least one person needs a share above zero.";

    private SplitCalculator() {}

    /**
     * What each participant owes.
     *
     * @param type        how the expense is divided
     * @param amountMinor the amount of the expense, 1 to {@link Money#MAX_MINOR}
     * @param values      one entry per participant, in list order: null for EQUAL, the amount for EXACT, basis points
     *                    for PERCENT, the share count for SHARES
     * @return the owed amount of each participant, in the order of {@code values}, adding up to {@code amountMinor}
     * @throws InvalidRequestException (a 400) when the amount, the number of participants or a value breaks a rule
     */
    public static long[] compute(SplitType type, long amountMinor, List<Long> values) {
        Money.requireAmount(amountMinor);
        if (values.isEmpty()) {
            throw new InvalidRequestException(NO_PARTICIPANTS);
        }
        return switch (type) {
            case EQUAL -> {
                requireNoValues(values);
                long[] weights = new long[values.size()];
                Arrays.fill(weights, 1);
                yield allocate(amountMinor, weights);
            }
            case EXACT -> exact(amountMinor, values);
            case PERCENT -> {
                long[] weights = weights(values, BASIS_POINTS, PERCENT_RANGE);
                if (Arrays.stream(weights).sum() != BASIS_POINTS) {
                    throw new InvalidRequestException(PERCENT_TOTAL);
                }
                yield allocate(amountMinor, weights);
            }
            case SHARES -> {
                long[] weights = weights(values, MAX_SHARES, SHARES_RANGE);
                if (Arrays.stream(weights).sum() == 0) {
                    throw new InvalidRequestException(SHARES_NONE);
                }
                yield allocate(amountMinor, weights);
            }
        };
    }

    private static void requireNoValues(List<Long> values) {
        if (values.stream().anyMatch(value -> value != null)) {
            throw new InvalidRequestException(EQUAL_TAKES_NO_VALUES);
        }
    }

    private static long[] exact(long amountMinor, List<Long> values) {
        long[] owed = weights(values, Money.MAX_MINOR, EXACT_RANGE);
        if (Arrays.stream(owed).sum() != amountMinor) {
            throw new InvalidRequestException(EXACT_TOTAL);
        }
        return owed;
    }

    /** The values as numbers: each one present and from 0 to {@code max}. */
    private static long[] weights(List<Long> values, long max, String outOfRange) {
        long[] numbers = new long[values.size()];
        for (int i = 0; i < numbers.length; i++) {
            Long value = values.get(i);
            if (value == null) {
                throw new InvalidRequestException(VALUE_MISSING);
            }
            if (value < 0 || value > max) {
                throw new InvalidRequestException(outOfRange);
            }
            numbers[i] = value;
        }
        return numbers;
    }

    /**
     * Largest-remainder allocation of {@code amountMinor} over the weights, which are not all zero. The sum of the
     * remainders is W times the units left over, and each remainder is below W, so more participants than that have a
     * remainder: a participant with weight 0 never receives a unit.
     */
    static long[] allocate(long amountMinor, long[] weights) {
        long total = Arrays.stream(weights).sum();
        int count = weights.length;
        long[] owed = new long[count];
        long[] remainder = new long[count];
        long assigned = 0;
        for (int i = 0; i < count; i++) {
            long product = Math.multiplyExact(amountMinor, weights[i]);
            owed[i] = product / total;
            remainder[i] = product % total;
            assigned += owed[i];
        }
        Integer[] ranking = new Integer[count];
        Arrays.setAll(ranking, i -> i);
        Arrays.sort(ranking, Comparator.<Integer>comparingLong(i -> remainder[i]).reversed().thenComparingInt(i -> i));
        for (long k = 0; k < amountMinor - assigned; k++) {
            owed[ranking[(int) k]]++;
        }
        return owed;
    }
}

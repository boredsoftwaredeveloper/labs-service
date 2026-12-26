package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;

import dev.bored.labs.expenses.domain.SplitType;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Seeded random splits against a reference written the plain way, in {@link BigInteger}, which cannot overflow and
 * picks the participants that get a leftover unit by scanning instead of sorting.
 */
class SplitPropertyTest {

    private static final int ROUNDS = 20_000;

    /** The split types that round: EXACT only repeats its values. */
    private static final SplitType[] WEIGHTED = {SplitType.EQUAL, SplitType.PERCENT, SplitType.SHARES};

    /** The four steps of the contract, one participant at a time. */
    private static long[] reference(long amount, long[] weights) {
        BigInteger total = BigInteger.valueOf(Arrays.stream(weights).sum());
        BigInteger[] floor = new BigInteger[weights.length];
        BigInteger[] remainder = new BigInteger[weights.length];
        BigInteger assigned = BigInteger.ZERO;
        for (int i = 0; i < weights.length; i++) {
            BigInteger[] divided = BigInteger.valueOf(amount).multiply(BigInteger.valueOf(weights[i])).divideAndRemainder(total);
            floor[i] = divided[0];
            remainder[i] = divided[1];
            assigned = assigned.add(divided[0]);
        }
        long leftover = BigInteger.valueOf(amount).subtract(assigned).longValueExact();
        boolean[] taken = new boolean[weights.length];
        long[] owed = new long[weights.length];
        for (long unit = 0; unit < leftover; unit++) {
            int best = -1;
            for (int i = 0; i < weights.length; i++) {
                if (!taken[i] && (best < 0 || remainder[i].compareTo(remainder[best]) > 0)) {
                    best = i;
                }
            }
            taken[best] = true;
        }
        for (int i = 0; i < weights.length; i++) {
            owed[i] = floor[i].longValueExact() + (taken[i] ? 1 : 0);
        }
        return owed;
    }

    private static long amount(Random random) {
        return switch (random.nextInt(6)) {
            case 0 -> 1 + random.nextInt(20);
            case 1 -> 1 + random.nextInt(100_000);
            case 2 -> 1 + (long) (random.nextDouble() * Money.MAX_MINOR);
            case 3 -> Money.MAX_MINOR - random.nextInt(3);
            case 4 -> 1;
            default -> 1 + random.nextInt(10_000_000);
        };
    }

    /** {@code count} basis points that add up to 10000, some of them zero. */
    private static long[] basisPoints(Random random, int count) {
        long[] cuts = new long[count + 1];
        for (int i = 1; i < count; i++) {
            cuts[i] = random.nextInt(2) == 0 ? random.nextInt(10_001) : cuts[i - 1];
        }
        cuts[count] = SplitCalculator.BASIS_POINTS;
        Arrays.sort(cuts);
        long[] parts = new long[count];
        for (int i = 0; i < count; i++) {
            parts[i] = cuts[i + 1] - cuts[i];
        }
        return parts;
    }

    private static long[] shares(Random random, int count) {
        long[] shares = new long[count];
        int ceiling = random.nextBoolean() ? 5 : (int) SplitCalculator.MAX_SHARES;
        for (int i = 0; i < count; i++) {
            shares[i] = random.nextInt(4) == 0 ? 0 : random.nextInt(ceiling + 1);
        }
        if (Arrays.stream(shares).sum() == 0) {
            shares[random.nextInt(count)] = 1 + random.nextInt(ceiling);
        }
        return shares;
    }

    private static List<Long> boxed(long[] numbers) {
        List<Long> boxed = new ArrayList<>();
        Arrays.stream(numbers).forEach(boxed::add);
        return boxed;
    }

    @Test
    void weightedSplitsMatchTheReferenceAndNeverLoseOrInventAUnit() {
        Random random = new Random(20_261_225L);
        for (int round = 0; round < ROUNDS; round++) {
            int count = 1 + random.nextInt(30);
            long amount = amount(random);
            SplitType type = WEIGHTED[random.nextInt(WEIGHTED.length)];
            long[] weights = switch (type) {
                case PERCENT -> basisPoints(random, count);
                case SHARES -> shares(random, count);
                default -> {
                    long[] ones = new long[count];
                    Arrays.fill(ones, 1);
                    yield ones;
                }
            };
            List<Long> values = type == SplitType.EQUAL ? Arrays.asList(new Long[count]) : boxed(weights);
            String description = type + " " + amount + " " + Arrays.toString(weights);

            long[] owed = SplitCalculator.compute(type, amount, values);

            assertThat(owed).as(description).containsExactly(reference(amount, weights));
            assertThat(Arrays.stream(owed).sum()).as(description).isEqualTo(amount);
            long total = Arrays.stream(weights).sum();
            for (int i = 0; i < count; i++) {
                BigInteger exact = BigInteger.valueOf(amount).multiply(BigInteger.valueOf(weights[i]));
                BigInteger floor = exact.divide(BigInteger.valueOf(total));
                assertThat(BigInteger.valueOf(owed[i])).as(description + " at " + i)
                        .isBetween(floor, floor.add(BigInteger.ONE));
                if (weights[i] == 0) {
                    assertThat(owed[i]).as(description + " at " + i).isZero();
                }
            }
        }
    }

    @Test
    void exactSplitsOweTheirValues() {
        Random random = new Random(7);
        for (int round = 0; round < ROUNDS / 10; round++) {
            int count = 1 + random.nextInt(30);
            long amount = amount(random);
            long[] cuts = new long[count + 1];
            for (int i = 1; i < count; i++) {
                cuts[i] = (long) (random.nextDouble() * (amount + 1));
            }
            cuts[count] = amount;
            Arrays.sort(cuts);
            long[] values = new long[count];
            for (int i = 0; i < count; i++) {
                values[i] = cuts[i + 1] - cuts[i];
            }

            assertThat(SplitCalculator.compute(SplitType.EXACT, amount, boxed(values))).containsExactly(values);
        }
    }
}

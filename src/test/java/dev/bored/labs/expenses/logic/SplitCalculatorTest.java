package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.bored.labs.expenses.domain.SplitType;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class SplitCalculatorTest {

    private static List<BigDecimal> values(String... v) {
        List<BigDecimal> out = new ArrayList<>();
        for (String s : v) out.add(new BigDecimal(s));
        return out;
    }

    @Test
    void equalSplitSpreadsOddCentsFairly() {
        // 10.00 / 3 = 3.33 remainder 0.01, and the extra cent goes to the first person.
        assertArrayEquals(new long[] {334, 333, 333},
                SplitCalculator.compute(SplitType.EQUAL, 1000, values("0", "0", "0"), "USD"));
    }

    @Test
    void percentSplit() {
        assertArrayEquals(new long[] {3333, 3333, 3334},
                SplitCalculator.compute(SplitType.PERCENT, 10000, values("33.33", "33.33", "33.34"), "USD"));
    }

    @Test
    void percentMustTotalOneHundred() {
        InvalidRequestException e = assertThrows(InvalidRequestException.class,
                () -> SplitCalculator.compute(SplitType.PERCENT, 10000, values("50", "40"), "USD"));
        assertEquals("Percentages add up to 90%. They need to total 100%.", e.getMessage());
    }

    @Test
    void sharesAreProportional() {
        // 1 share vs 2 shares of 10.00: 3.33 and 6.67, with the odd cent going to the bigger remainder.
        assertArrayEquals(new long[] {333, 667},
                SplitCalculator.compute(SplitType.SHARES, 1000, values("1", "2"), "USD"));
    }

    @Test
    void exactAmountsMustMatchTheTotal() {
        assertArrayEquals(new long[] {700, 300},
                SplitCalculator.compute(SplitType.EXACT, 1000, values("7.00", "3"), "USD"));
        InvalidRequestException under = assertThrows(InvalidRequestException.class,
                () -> SplitCalculator.compute(SplitType.EXACT, 1000, values("7", "2"), "USD"));
        assertEquals("1.00 USD is still unassigned.", under.getMessage());
        InvalidRequestException over = assertThrows(InvalidRequestException.class,
                () -> SplitCalculator.compute(SplitType.EXACT, 1000, values("7", "4.5"), "USD"));
        assertEquals("The amounts are 1.50 USD over the total.", over.getMessage());
    }

    @Test
    void zeroDecimalCurrenciesRejectFractions() {
        assertArrayEquals(new long[] {40, 60},
                SplitCalculator.compute(SplitType.EXACT, 100, values("40", "60"), "JPY"));
        assertThrows(InvalidRequestException.class,
                () -> SplitCalculator.compute(SplitType.EXACT, 100, values("40.5", "59.5"), "JPY"));
    }

    @Test
    void sharesNeedAtLeastOnePositive() {
        assertThrows(InvalidRequestException.class,
                () -> SplitCalculator.compute(SplitType.SHARES, 1000, values("0", "0"), "USD"));
    }

    @Test
    void partsAlwaysAddUpToTheTotal() {
        Random rnd = new Random(1);
        for (int round = 0; round < 2000; round++) {
            int n = 1 + rnd.nextInt(9);
            long total = 1 + rnd.nextInt(2_000_000);
            List<BigDecimal> weights = new ArrayList<>();
            for (int i = 0; i < n; i++) weights.add(BigDecimal.valueOf(1 + rnd.nextInt(97), rnd.nextInt(3)));
            long[] parts = SplitCalculator.allocate(total, weights);
            long sum = 0;
            for (long p : parts) {
                sum += p;
            }
            assertEquals(total, sum);
        }
    }
}

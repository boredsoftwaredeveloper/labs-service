package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void convertsToAndFromMinorUnits() {
        assertEquals(1250, Money.toMinor(new BigDecimal("12.50"), "USD"));
        assertEquals(1200, Money.toMinor(new BigDecimal("12"), "USD"));
        assertEquals(100, Money.toMinor(new BigDecimal("100"), "JPY"));
        assertEquals("12.50", Money.fromMinor(1250, "USD").toPlainString());
        assertEquals("100", Money.fromMinor(100, "JPY").toPlainString());
    }

    @Test
    void rejectsExtraPrecisionAndHugeAmounts() {
        assertThrows(InvalidRequestException.class, () -> Money.toMinor(new BigDecimal("12.505"), "USD"));
        assertThrows(InvalidRequestException.class, () -> Money.toMinor(new BigDecimal("100.5"), "JPY"));
        assertThrows(InvalidRequestException.class, () -> Money.toMinor(new BigDecimal("999999999999999"), "USD"));
    }

    @Test
    void trailingZerosBeyondPrecisionAreHarmless() {
        assertEquals(1250, Money.toMinor(new BigDecimal("12.5000"), "USD"));
    }

    @Test
    void rejectsAnUnknownCurrencyAndFallsBackToTwoDigitsWhenACurrencyHasNoMinorUnit() {
        assertThrows(InvalidRequestException.class, () -> Money.digits("ZZZ"));
        assertEquals(2, Money.digits("XXX"));
    }

    @Test
    void rejectsAnAmountBeyondTheRangeOfALong() {
        assertThrows(InvalidRequestException.class, () -> Money.toMinor(new BigDecimal("99999999999999999999"), "USD"));
    }
}

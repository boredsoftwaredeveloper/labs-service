package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.common.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    @Test
    void theLargestAmountIsOneHundredBillionMinorUnits() {
        assertThat(Money.MAX_MINOR).isEqualTo(100_000_000_000L);
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 10_001, 99_999_999_999L, 100_000_000_000L})
    void anAmountFromOneToTheMaximumIsAccepted(long amountMinor) {
        assertThatCode(() -> Money.requireAmount(amountMinor)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, -100_000_000_000L, 100_000_000_001L, Long.MIN_VALUE, Long.MAX_VALUE})
    void anAmountOutOfRangeIsRefusedWithoutRepeatingIt(long amountMinor) {
        assertThatThrownBy(() -> Money.requireAmount(amountMinor))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("The amount must be a whole number from 1 to 100000000000.");
    }
}

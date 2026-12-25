package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.common.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CurrenciesTest {

    @ParameterizedTest
    @ValueSource(strings = {"INR", "USD", "EUR", "JPY", "BHD"})
    void anIsoCurrencyCodeIsKnown(String code) {
        assertThat(Currencies.isKnown(code)).isTrue();
        assertThat(Currencies.require(code)).isEqualTo(code);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "inr", "Inr", "IN", "INRR", "ZZZ", " INR", "I N", "123", "RUPEE"})
    void anythingElseIsNotACurrency(String code) {
        assertThat(Currencies.isKnown(code)).isFalse();
    }

    @Test
    void requiringAnUnknownCurrencyIsABadRequestThatDoesNotRepeatTheCode() {
        assertThatThrownBy(() -> Currencies.require("ZZZ"))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("That currency isn't recognised.");
    }
}

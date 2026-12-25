package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EmailMaskTest {

    @Test
    void keepsTheFirstCharacterOfTheLocalPartAndTheDomain() {
        assertThat(EmailMask.mask("ben@example.com")).isEqualTo("b***@example.com");
        assertThat(EmailMask.mask("a@x.org")).isEqualTo("a***@x.org");
        assertThat(EmailMask.mask("long.name+tag@sub.example.com")).isEqualTo("l***@sub.example.com");
    }

    @Test
    void keepsAWholeFirstCharacterEvenOutsideTheBasicPlane() {
        assertThat(EmailMask.mask("\uD83D\uDE00x@example.com")).isEqualTo("\uD83D\uDE00***@example.com");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void thereIsNothingToMaskWithoutAnAddress(String email) {
        assertThat(EmailMask.mask(email)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-at-sign", "@example.com"})
    void aValueThatIsNotAnAddressRevealsNothing(String value) {
        assertThat(EmailMask.mask(value)).isEqualTo("***");
    }
}

package dev.bored.labs.expenses.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ExpenseSplitTest {

    @Test
    void holdsWhatItWasCreatedWith() {
        ExpenseSplit split = new ExpenseSplit(null, null, 250);
        assertThat(split.getOwedMinor()).isEqualTo(250);
        assertThat(split.getId()).isNull();
        assertThat(split.getExpense()).isNull();
        assertThat(split.getUser()).isNull();
    }
}

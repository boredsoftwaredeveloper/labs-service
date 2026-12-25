package dev.bored.labs.expenses.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ExpenseServiceParsedTest {

    @Test
    void comparesTheOwedAmountsByContentNotByReference() {
        ExpenseService.Parsed a = new ExpenseService.Parsed(null, 1000, List.of(), new long[] {400, 600});
        ExpenseService.Parsed same = new ExpenseService.Parsed(null, 1000, List.of(), new long[] {400, 600});
        ExpenseService.Parsed other = new ExpenseService.Parsed(null, 1000, List.of(), new long[] {500, 500});

        assertThat(a).isEqualTo(same).hasSameHashCodeAs(same).isNotEqualTo(other);
        assertThat(a.equals(null)).isFalse();
        assertThat(a).isNotEqualTo("not a Parsed");
        assertThat(a).isNotEqualTo(new ExpenseService.Parsed(null, 999, List.of(), new long[] {400, 600}));
        assertThat(a.toString()).contains("owed=[400, 600]").contains("total=1000");
    }
}

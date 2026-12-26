package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;

import dev.bored.labs.expenses.logic.Totals.Position;
import java.util.List;
import org.junit.jupiter.api.Test;

class TotalsTest {

    private static List<String> totals(Position... positions) {
        return Totals.of(List.of(positions), (currency, owed, owes) -> currency + ":" + owed + "/" + owes);
    }

    @Test
    void whatIsOwedAndWhatIsOwedByTheOwnerAreAddedSeparatelyAndNeverSetAgainstEachOther() {
        assertThat(totals(new Position("INR", 524), new Position("INR", -100), new Position("INR", 76)))
                .containsExactly("INR:600/100");
    }

    @Test
    void aGroupWithNothingOwedStillMakesItsCurrencyAppear() {
        assertThat(totals(new Position("USD", 0))).containsExactly("USD:0/0");
    }

    @Test
    void currenciesComeInOrderOfTheirCode() {
        assertThat(totals(new Position("USD", 5), new Position("EUR", -5), new Position("INR", 0)))
                .containsExactly("EUR:0/5", "INR:0/0", "USD:5/0");
    }

    @Test
    void noGroupsMeansNoTotals() {
        assertThat(totals()).isEmpty();
    }
}

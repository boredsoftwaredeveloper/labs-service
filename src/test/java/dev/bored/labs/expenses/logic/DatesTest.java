package dev.bored.labs.expenses.logic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.common.exception.InvalidRequestException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class DatesTest {

    private static final String MESSAGE =
            "The date must be a real calendar date written YYYY-MM-DD, from 2000-01-01 to 2100-12-31.";

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-25", "2000-01-01", "2100-12-31", "2024-02-29", "2026-01-01", "2099-07-04"})
    void aCalendarDateInsideTheWindowIsRead(String text) {
        assertThat(Dates.parse(text)).isEqualTo(LocalDate.parse(text));
    }

    @Test
    void theWindowIsTheYearsTwoThousandToTwoThousandOneHundred() {
        assertThat(Dates.EARLIEST).isEqualTo(LocalDate.of(2000, 1, 1));
        assertThat(Dates.LATEST).isEqualTo(LocalDate.of(2100, 12, 31));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            " ", "2026-12-25 ", " 2026-12-25", "2026-12-25T23:59:59Z", "2026-12-25T00:00:00", "2026-12-25Z",
            "20261225", "2026-1-5", "2026/12/25", "25-12-2026", "12/25/2026", "[2026,12,25]", "not a date",
            "2026-13-01", "2026-00-10", "2026-12-32", "2026-02-30", "2025-02-29", "2100-02-29",
            "1999-12-31", "2101-01-01", "9999-12-31", "+12345-01-01", "-0001-01-01", "+2026-12-25",
            "\u0662\u0660\u0662\u0666-\u0661\u0662-\u0662\u0665"})
    void anythingButARealDateWrittenYyyyMmDdInsideTheWindowIsRefused(String text) {
        assertThatThrownBy(() -> Dates.parse(text))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage(MESSAGE);
    }

    @Test
    void theRefusalNeverRepeatsTheText() {
        assertThatThrownBy(() -> Dates.parse("2999-01-02")).hasMessageNotContaining("2999");
    }
}

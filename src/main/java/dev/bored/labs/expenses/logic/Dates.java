package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * The dates of expenses and payments. A date arrives as text and is read here, not by the JSON mapper, because the
 * mapper also accepts a timestamp, an array of numbers and a plain number for a date. Only {@code YYYY-MM-DD} is
 * accepted, and only inside a fixed window: it needs no clock, so it has no time-zone edge, and it still stops absurd
 * dates.
 */
public final class Dates {

    /** The first date that is accepted. */
    public static final LocalDate EARLIEST = LocalDate.of(2000, 1, 1);

    /** The last date that is accepted. */
    public static final LocalDate LATEST = LocalDate.of(2100, 12, 31);

    private static final String INVALID = "The date must be a real calendar date written YYYY-MM-DD, "
            + "from 2000-01-01 to 2100-12-31.";

    private Dates() {
    }

    /**
     * The date a text names.
     *
     * @param text the date as the caller wrote it
     * @return the date, between {@link #EARLIEST} and {@link #LATEST}
     * @throws InvalidRequestException (a 400) when the text is not exactly {@code YYYY-MM-DD}, is not a calendar date,
     *                                 or is outside the window; the message never repeats the text
     */
    public static LocalDate parse(String text) {
        if (text == null) {
            throw new InvalidRequestException(INVALID);
        }
        LocalDate date;
        try {
            date = LocalDate.parse(text);
        } catch (DateTimeParseException notADate) {
            throw new InvalidRequestException(INVALID);
        }
        if (date.isBefore(EARLIEST) || date.isAfter(LATEST)) {
            throw new InvalidRequestException(INVALID);
        }
        return date;
    }
}

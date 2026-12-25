package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;

/**
 * All money is stored and calculated in minor units (cents, paise) as a long, and it crosses the wire as an integer, so
 * nothing here parses or prints a decimal. Floating point is never used for amounts.
 */
public final class Money {

    /** Upper bound per amount, in minor units. Prevents overflow and obvious typos. */
    public static final long MAX_MINOR = 100_000_000_000L;

    private static final String AMOUNT_RANGE = "The amount must be a whole number from 1 to 100000000000.";

    private Money() {}

    /**
     * Checks an amount of money: a positive whole number of minor units, at most {@link #MAX_MINOR}.
     *
     * @throws InvalidRequestException (a 400) otherwise; the message never repeats the amount
     */
    public static void requireAmount(long amountMinor) {
        if (amountMinor < 1 || amountMinor > MAX_MINOR) {
            throw new InvalidRequestException(AMOUNT_RANGE);
        }
    }
}

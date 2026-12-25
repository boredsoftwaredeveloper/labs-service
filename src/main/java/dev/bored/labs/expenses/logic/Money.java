package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;

/**
 * All money is stored and calculated in minor units (cents, paise) as a long.
 * That keeps arithmetic exact; floating point is never used for amounts.
 */
public final class Money {

    /** Upper bound per amount, in minor units. Prevents overflow and obvious typos. */
    public static final long MAX_MINOR = 100_000_000_000L;

    private Money() {}

    public static int digits(String currencyCode) {
        try {
            int d = Currency.getInstance(currencyCode).getDefaultFractionDigits();
            return d < 0 ? 2 : d;
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("Unknown currency: " + currencyCode);
        }
    }

    /** Converts a decimal amount to minor units, rejecting more precision than the currency has. */
    public static long toMinor(BigDecimal amount, String currencyCode) {
        int digits = digits(currencyCode);
        if (amount.stripTrailingZeros().scale() > digits) {
            throw new InvalidRequestException(
                    "Amounts in " + currencyCode + " can have at most " + digits + " decimal places.");
        }
        long minor;
        try {
            minor = amount.movePointRight(digits).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
        } catch (ArithmeticException e) {
            throw new InvalidRequestException("That amount is too large.");
        }
        if (Math.abs(minor) > MAX_MINOR) {
            throw new InvalidRequestException("That amount is too large.");
        }
        return minor;
    }

    public static BigDecimal fromMinor(long minor, String currencyCode) {
        return BigDecimal.valueOf(minor, digits(currencyCode));
    }
}

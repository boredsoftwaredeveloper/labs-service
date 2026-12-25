package dev.bored.labs.expenses.logic;

import dev.bored.common.exception.InvalidRequestException;
import dev.bored.common.util.StringUtils;
import java.util.Currency;
import java.util.regex.Pattern;

/** ISO 4217 currency codes: three upper-case letters that the JDK knows as a currency. */
public final class Currencies {

    private static final Pattern CODE = Pattern.compile("[A-Z]{3}");

    private Currencies() {
    }

    public static boolean isKnown(String code) {
        if (StringUtils.isBlank(code) || !CODE.matcher(code).matches()) {
            return false;
        }
        try {
            Currency.getInstance(code);
            return true;
        } catch (IllegalArgumentException unknown) {
            return false;
        }
    }

    /**
     * The code itself when it is a known currency.
     *
     * @throws InvalidRequestException (a 400) otherwise; the message never repeats the code
     */
    public static String require(String code) {
        if (!isKnown(code)) {
            throw new InvalidRequestException("That currency isn't recognised.");
        }
        return code;
    }
}

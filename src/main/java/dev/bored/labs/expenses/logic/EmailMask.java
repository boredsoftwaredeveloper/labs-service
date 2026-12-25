package dev.bored.labs.expenses.logic;

import dev.bored.common.util.StringUtils;

/** Hides a contact email: the API never returns a full address, and only to its owner. */
public final class EmailMask {

    private static final String STARS = "***";

    private EmailMask() {
    }

    /**
     * {@code ben@example.com} becomes {@code b***@example.com}: the first character of the local part, three asterisks,
     * then the domain.
     *
     * @param email the stored address, or null
     * @return the masked address, or null when there is no address
     */
    public static String mask(String email) {
        if (StringUtils.isBlank(email)) {
            return null;
        }
        int at = email.lastIndexOf('@');
        if (at < 1) {
            return STARS;
        }
        return new StringBuilder()
                .appendCodePoint(email.codePointAt(0))
                .append(STARS)
                .append(email, at, email.length())
                .toString();
    }
}

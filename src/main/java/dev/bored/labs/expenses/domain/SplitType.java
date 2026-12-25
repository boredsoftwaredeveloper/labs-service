package dev.bored.labs.expenses.domain;

public enum SplitType {
    /** Everyone included pays the same (any odd cents are spread fairly). */
    EQUAL,
    /** Each person's amount is given explicitly and must add up to the total. */
    EXACT,
    /** Each person's percentage is given and must add up to 100. */
    PERCENT,
    /** Each person's share count is given; amounts are proportional. */
    SHARES
}

package dev.bored.labs.expenses.domain;

import java.io.Serializable;

/** Primary key of {@link ExpenseSplit}. */
public record ExpenseSplitId(Long expenseId, Long personId) implements Serializable {
}

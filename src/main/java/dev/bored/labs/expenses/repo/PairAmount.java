package dev.bored.labs.expenses.repo;

/** Aggregate row: "debtor owes creditor amount" (minor units). Built by JPQL constructor expressions. */
public record PairAmount(Long debtor, Long creditor, Long amount) {}

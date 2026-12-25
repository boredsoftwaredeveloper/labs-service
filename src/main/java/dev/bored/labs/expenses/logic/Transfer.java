package dev.bored.labs.expenses.logic;

/** "from pays to amountMinor". Users are referred to by id so this stays framework-free. */
public record Transfer(long from, long to, long amountMinor) {}

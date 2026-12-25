package dev.bored.labs.expenses.domain;

import java.io.Serializable;

/** Primary key of {@link MemberNet}. */
public record MemberNetId(Long groupId, Long personId) implements Serializable {
}

package dev.bored.labs.expenses.domain;

import java.io.Serializable;

/** Primary key of {@link GroupMember}. */
public record GroupMemberId(Long groupId, Long personId) implements Serializable {
}

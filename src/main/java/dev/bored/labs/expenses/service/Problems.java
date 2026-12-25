package dev.bored.labs.expenses.service;

import dev.bored.common.exception.NotFoundException;
import dev.bored.labs.common.web.ConflictException;

/**
 * The fixed sentences of the refusals, in one place. They are the contract's, they never repeat what the caller sent,
 * and an id of another account is refused with the same 404 as an unknown one.
 */
final class Problems {

    private Problems() {
    }

    static NotFoundException personNotFound() {
        return new NotFoundException("That person does not exist.");
    }

    static ConflictException peopleLimit(int limit) {
        return new ConflictException("The account already holds %d people.".formatted(limit));
    }

    static ConflictException ownRecordCannotBeUpdated() {
        return new ConflictException("The id is the owner's own record. Use PUT /me.");
    }

    static ConflictException ownRecordCannotBeDeleted() {
        return new ConflictException("The id is the owner's own record. It cannot be deleted.");
    }

    static ConflictException personInGroup() {
        return new ConflictException("The person is still in a group. Remove them from the groups first.");
    }
}

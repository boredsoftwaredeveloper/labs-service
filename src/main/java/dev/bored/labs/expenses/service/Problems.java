package dev.bored.labs.expenses.service;

import dev.bored.common.exception.InvalidRequestException;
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

    static NotFoundException groupNotFound() {
        return new NotFoundException("That group does not exist.");
    }

    static NotFoundException notAMember() {
        return new NotFoundException("That person is not a member of this group.");
    }

    static ConflictException groupsLimit(int limit) {
        return new ConflictException("The account already holds %d groups.".formatted(limit));
    }

    static ConflictException membersLimit(int limit) {
        return new ConflictException("The group already has %d members.".formatted(limit));
    }

    static ConflictException staleVersion() {
        return new ConflictException("This was changed after you read it. Reload and try again.");
    }

    static ConflictException currencyLocked() {
        return new ConflictException("The currency cannot change because the group has expenses or settlements.");
    }

    static ConflictException groupNotSettled() {
        return new ConflictException("The group is not settled up. Repeat with force=true to delete it anyway.");
    }

    static ConflictException memberHasActivity() {
        return new ConflictException("The person still has expenses or payments in this group.");
    }

    static NotFoundException expenseNotFound() {
        return new NotFoundException("That expense does not exist.");
    }

    static NotFoundException settlementNotFound() {
        return new NotFoundException("That settlement does not exist.");
    }

    static ConflictException expensesLimit(int limit) {
        return new ConflictException("The account already holds %d expenses.".formatted(limit));
    }

    static ConflictException groupExpensesLimit(int limit) {
        return new ConflictException("The group already holds %d expenses.".formatted(limit));
    }

    static ConflictException settlementsLimit(int limit) {
        return new ConflictException("The account already holds %d settlements.".formatted(limit));
    }

    static InvalidRequestException personNotInGroup() {
        return new InvalidRequestException("Everyone named must be a member of the group.");
    }

    static InvalidRequestException duplicateParticipant() {
        return new InvalidRequestException("Each person can appear only once in the split.");
    }

    static InvalidRequestException paymentToSelf() {
        return new InvalidRequestException("A payment needs two different people.");
    }

    static ConflictException changedWhileReading() {
        return new ConflictException("The group changed while it was being read. Try again.");
    }

    static InvalidRequestException duplicateRef() {
        return new InvalidRequestException("Each ref can be used only once.");
    }

    static InvalidRequestException memberNotAPerson() {
        return new InvalidRequestException("Every member of a group must be one of the people.");
    }

    static InvalidRequestException selfNotAPerson() {
        return new InvalidRequestException("selfRef must be one of the people.");
    }

    static InvalidRequestException owedMismatch() {
        return new InvalidRequestException("The owed amounts must add up to the amount of the expense.");
    }

    static InvalidRequestException overGuestLimits() {
        return new InvalidRequestException("That is more than guest mode allows.");
    }

    static InvalidRequestException notALedgerExport() {
        return new InvalidRequestException("This is not a LedgerExport document of version 1.");
    }

    static InvalidRequestException importOverLimits() {
        return new InvalidRequestException("The document holds more than one account can hold.");
    }

    static InvalidRequestException importIdTwice() {
        return new InvalidRequestException("Each person of the document needs an id of their own.");
    }

    static InvalidRequestException importSelfTwice() {
        return new InvalidRequestException("Only one person can be marked as the owner.");
    }

    /** What the account would hold after the import, which is more than it may: {@code what} is people, groups and so on. */
    static ConflictException importPastLimit(int limit, String what) {
        return new ConflictException("The import would take the account past %d %s.".formatted(limit, what));
    }
}

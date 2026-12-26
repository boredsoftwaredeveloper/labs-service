package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.SplitType;
import dev.bored.labs.expenses.logic.Dates;
import dev.bored.labs.expenses.logic.SplitCalculator;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseInput;
import dev.bored.labs.expenses.web.ExpenseDtos.SplitRequest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The rules of one expense, the same for every way one gets in: the create and the update request and each expense of
 * an import. The shape of the fields (lengths, ranges, what must be present) is checked by bean validation before; this
 * checks the rest: the date, who takes part, and the split.
 */
final class ExpenseRules {

    private ExpenseRules() {
    }

    /**
     * An expense that follows the rules.
     *
     * @param paidBy the person who paid
     * @param shares the participants in the order they were sent
     */
    record Checked(String description, long amountMinor, LocalDate date, SplitType splitType, UUID paidBy,
                   List<Share> shares) {
    }

    /**
     * One participant.
     *
     * @param value the value that was sent for the person, or null
     */
    record Share(UUID person, Long value, long owedMinor) {
    }

    /**
     * Checks an expense and works out what each participant owes.
     *
     * @param members the people of the group the expense is for
     * @throws dev.bored.common.exception.InvalidRequestException (a 400) when a rule is broken; the message never repeats
     *                                                            what was sent
     */
    static Checked check(ExpenseInput input, Set<UUID> members) {
        LocalDate date = Dates.parse(input.date());
        List<SplitRequest> splits = input.splits();
        Set<UUID> seen = new HashSet<>();
        for (SplitRequest split : splits) {
            if (!seen.add(split.personId())) {
                throw Problems.duplicateParticipant();
            }
            if (!members.contains(split.personId())) {
                throw Problems.personNotInGroup();
            }
        }
        if (!members.contains(input.paidByPersonId())) {
            throw Problems.personNotInGroup();
        }
        long[] owed = SplitCalculator.compute(input.splitType(), input.amountMinor(),
                splits.stream().map(SplitRequest::value).toList());
        List<Share> shares = new ArrayList<>(splits.size());
        for (int i = 0; i < owed.length; i++) {
            shares.add(new Share(splits.get(i).personId(), splits.get(i).value(), owed[i]));
        }
        return new Checked(input.description(), input.amountMinor(), date, input.splitType(), input.paidByPersonId(), shares);
    }
}

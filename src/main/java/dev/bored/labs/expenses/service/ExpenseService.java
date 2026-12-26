package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.Expense;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.ExpenseSplit;
import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.ExpenseRepository.ExpenseRow;
import dev.bored.labs.expenses.repo.ExpenseSplitRepository;
import dev.bored.labs.expenses.repo.ExpenseSplitRepository.SplitRow;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository.Counts;
import dev.bored.labs.expenses.service.ExpenseRules.Checked;
import dev.bored.labs.expenses.service.ExpenseRules.Share;
import dev.bored.labs.expenses.service.Participants.Context;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseDto;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseInput;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpensePage;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseSplitDto;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseUpdateRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/**
 * The expenses of a group. A group, an expense and a person are only ever found through the owner, so another account's
 * id is answered like an unknown one. Writes run under the account's ledger lock and use the rules of
 * {@link ExpenseRules}. Descriptions and amounts are never logged.
 */
@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final LedgerOwners ledger;
    private final LedgerOwnerRepository owners;
    private final GroupRepository groups;
    private final Participants participants;
    private final ExpenseRepository expenses;
    private final ExpenseSplitRepository splits;
    private final Limits limits;

    /** A page of the group's expenses, newest first, each with its splits in the order they were sent. */
    public ExpensePage list(UUID sub, UUID groupId, String before, Integer limit) {
        Cursor.Dated position = Cursor.decodeDated(before);
        int size = Cursor.pageSize(limit);
        ExpenseGroup group = groups.findByOwnerSubAndPublicId(sub, groupId).orElseThrow(Problems::groupNotFound);
        List<ExpenseRow> rows = expenses.findPage(sub, group.getId(), position.day(), position.created(), position.id(),
                Limit.of(size + 1));
        Cursor.Page<ExpenseRow> page = Cursor.pageBy(rows, size,
                row -> Cursor.encode(row.date(), row.createdAt(), row.id()), Function.identity());
        if (page.items().isEmpty()) {
            return new ExpensePage(List.of(), null);
        }
        Map<Long, List<SplitRow>> splitsOf = splits.findRows(sub, page.items().stream().map(ExpenseRow::id).toList())
                .stream().collect(Collectors.groupingBy(SplitRow::expenseId));
        // an expense deleted between the two reads has no splits left: it is no longer there
        List<ExpenseDto> items = page.items().stream()
                .filter(row -> splitsOf.containsKey(row.id()))
                .map(row -> dto(row, splitsOf.get(row.id())))
                .toList();
        return new ExpensePage(items, page.nextBefore());
    }

    /** Adds an expense to the group; the server works out what everyone owes. */
    public ExpenseDto create(UUID sub, UUID groupId, ExpenseRequest request) {
        return ledger.write(sub, owner -> {
            Context context = participants.context(sub, groupId);
            Checked checked = checked(sub, context, request);
            Counts counts = owners.countExpensesAndSettlements(sub, context.groupId());
            if (counts.accountExpenses() >= limits.expensesPerOwner()) {
                throw Problems.expensesLimit(limits.expensesPerOwner());
            }
            if (counts.groupExpenses() >= limits.expensesPerGroup()) {
                throw Problems.groupExpensesLimit(limits.expensesPerGroup());
            }
            Expense expense = expenses.save(new Expense(sub, context.groupId(), checked.description(),
                    checked.amountMinor(), context.members().get(checked.paidBy()), checked.splitType(), checked.date()));
            List<ExpenseSplit> added = new ArrayList<>();
            for (int position = 0; position < checked.shares().size(); position++) {
                added.add(split(sub, context, expense, checked.shares().get(position), position));
            }
            splits.saveAll(added);
            return dto(expense, checked);
        });
    }

    /**
     * Replaces the whole expense with the same rules as adding one. The version is counted up on every edit, an
     * identical one too; a stale version is a conflict. A participant that stays keeps its row, new ones are added and
     * the others removed.
     */
    public ExpenseDto update(UUID sub, UUID groupId, UUID expenseId, ExpenseUpdateRequest request) {
        return ledger.write(sub, owner -> {
            Context context = participants.context(sub, groupId);
            Checked checked = checked(sub, context, request);
            Expense expense = expenses.findByOwnerSubAndGroupIdAndPublicId(sub, context.groupId(), expenseId)
                    .orElseThrow(Problems::expenseNotFound);
            if (expense.getVersion() != request.version()) {
                throw Problems.staleVersion();
            }
            Map<Long, ExpenseSplit> existing = new HashMap<>();
            for (ExpenseSplit current : splits.findAllByOwnerSubAndExpenseId(sub, expense.getId())) {
                existing.put(current.getPersonId(), current);
            }
            expense.replace(checked.description(), checked.amountMinor(), context.members().get(checked.paidBy()),
                    checked.splitType(), checked.date());
            List<ExpenseSplit> added = new ArrayList<>();
            for (int position = 0; position < checked.shares().size(); position++) {
                Share share = checked.shares().get(position);
                ExpenseSplit current = existing.remove(context.members().get(share.person()));
                if (current == null) {
                    added.add(split(sub, context, expense, share, position));
                } else {
                    current.change(share.owedMinor(), share.value(), position);
                }
            }
            splits.saveAll(added);
            existing.values().forEach(splits::delete);
            return dto(expense, checked);
        });
    }

    /** Deletes the expense; the database removes its splits. */
    public void delete(UUID sub, UUID groupId, UUID expenseId) {
        ledger.run(sub, owner -> expenses.delete(
                expenses.findInGroup(sub, groupId, expenseId).orElseThrow(Problems::expenseNotFound)));
    }

    /** Everyone named has to be a member of the group; then the expense has to follow the rules. */
    private Checked checked(UUID sub, Context context, ExpenseInput input) {
        List<UUID> named = new ArrayList<>();
        named.add(input.paidByPersonId());
        input.splits().forEach(split -> named.add(split.personId()));
        participants.requireMembers(sub, context, named);
        return ExpenseRules.check(input, context.members().keySet());
    }

    private static ExpenseSplit split(UUID sub, Context context, Expense expense, Share share, int position) {
        return new ExpenseSplit(sub, context.groupId(), expense.getId(), context.members().get(share.person()),
                share.owedMinor(), share.value(), position);
    }

    private static ExpenseDto dto(Expense expense, Checked checked) {
        return new ExpenseDto(expense.getPublicId(), expense.getVersion(), expense.getDescription(),
                expense.getAmountMinor(), checked.paidBy(), expense.getSplitType(), expense.getExpenseDate(),
                checked.shares().stream()
                        .map(share -> new ExpenseSplitDto(share.person(), share.value(), share.owedMinor())).toList());
    }

    private static ExpenseDto dto(ExpenseRow row, List<SplitRow> splits) {
        return new ExpenseDto(row.publicId(), row.version(), row.description(), row.amountMinor(), row.paidBy(),
                row.splitType(), row.date(),
                splits.stream().map(split -> new ExpenseSplitDto(split.personId(), split.value(), split.owedMinor()))
                        .toList());
    }
}

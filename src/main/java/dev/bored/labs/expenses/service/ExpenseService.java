package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.domain.Expense;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.common.exception.ForbiddenException;
import dev.bored.common.exception.NotFoundException;
import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.logic.Money;
import dev.bored.labs.expenses.logic.SplitCalculator;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.web.Dtos;
import dev.bored.labs.expenses.web.Dtos.CreateExpenseRequest;
import dev.bored.labs.expenses.web.Dtos.ExpenseDto;
import dev.bored.labs.expenses.web.Dtos.SplitInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpenseService {

    private final ExpenseRepository expenses;
    private final GroupService groups;

    public ExpenseService(ExpenseRepository expenses, GroupService groups) {
        this.expenses = expenses;
        this.groups = groups;
    }

    @Transactional(readOnly = true)
    public List<ExpenseDto> list(AppUser me, long groupId) {
        ExpenseGroup group = groups.requireMember(groupId, me.getId());
        return expenses.findByExpenseGroupIdOrderByExpenseDateDescIdDesc(groupId).stream()
                .map(e -> Dtos.expense(e, group.getCurrency()))
                .toList();
    }

    @Transactional
    public ExpenseDto create(AppUser me, long groupId, CreateExpenseRequest req) {
        ExpenseGroup group = groups.requireMember(groupId, me.getId());
        Parsed p = parse(group, req);
        Expense expense = new Expense(group, req.description().trim(), p.total(), p.payer(), req.splitType(),
                req.date() != null ? req.date() : LocalDate.now(), me);
        for (int i = 0; i < p.participants().size(); i++) {
            expense.addSplit(p.participants().get(i), p.owed()[i]);
        }
        return Dtos.expense(expenses.save(expense), group.getCurrency());
    }

    /** Replaces an expense in place (same id, same author). Same rules as creating it, and the same people may change it. */
    @Transactional
    public ExpenseDto update(AppUser me, long groupId, long expenseId, CreateExpenseRequest req) {
        ExpenseGroup group = groups.requireMember(groupId, me.getId());
        Expense expense = find(groupId, expenseId);
        requireAuthorOrPayer(me, expense, "edit");
        Parsed p = parse(group, req);
        expense.edit(req.description().trim(), p.total(), p.payer(), req.splitType(),
                req.date() != null ? req.date() : expense.getExpenseDate());
        expense.getSplits().clear();
        // Delete the old rows before inserting the new ones: (expense_id, user_id) is unique in the schema.
        expenses.flush();
        for (int i = 0; i < p.participants().size(); i++) {
            expense.addSplit(p.participants().get(i), p.owed()[i]);
        }
        return Dtos.expense(expenses.save(expense), group.getCurrency());
    }

    /** What a request works out to. Package-private so its array-aware equality can be unit tested. */
    record Parsed(AppUser payer, long total, List<AppUser> participants, long[] owed) {

        // Records compare arrays by reference; owed holds amounts, so compare, hash and print its contents instead.
        @Override
        public boolean equals(Object o) {
            return o instanceof Parsed p
                    && total == p.total
                    && Objects.equals(payer, p.payer)
                    && Objects.equals(participants, p.participants)
                    && Arrays.equals(owed, p.owed);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hash(payer, total, participants) + Arrays.hashCode(owed);
        }

        @Override
        public String toString() {
            return "Parsed[payer=" + payer + ", total=" + total + ", participants=" + participants
                    + ", owed=" + Arrays.toString(owed) + "]";
        }
    }

    /** Validates the request against the group and works out what each person owes. Nothing is saved. */
    private Parsed parse(ExpenseGroup group, CreateExpenseRequest req) {
        String currency = group.getCurrency();
        Map<String, AppUser> members = groups.membersByEmail(group);

        AppUser payer = groups.memberOrFail(members, req.paidByEmail());
        long total = Money.toMinor(req.amount(), currency);
        if (total <= 0) {
            throw new InvalidRequestException("The amount must be greater than zero.");
        }

        List<AppUser> participants = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (SplitInput input : req.splits()) {
            AppUser person = groups.memberOrFail(members, input.email());
            if (!seen.add(person.getId())) {
                throw new InvalidRequestException(person.getEmail() + " appears more than once in the split.");
            }
            participants.add(person);
            values.add(input.value());
        }
        return new Parsed(payer, total, participants, SplitCalculator.compute(req.splitType(), total, values, currency));
    }

    private Expense find(long groupId, long expenseId) {
        return expenses.findById(expenseId)
                .filter(e -> e.getGroup().getId().equals(groupId))
                .orElseThrow(() -> new NotFoundException("That expense doesn’t exist."));
    }

    private static void requireAuthorOrPayer(AppUser me, Expense expense, String verb) {
        boolean allowed = me.getId().equals(expense.getCreatedBy().getId()) || me.getId().equals(expense.getPaidBy().getId());
        if (!allowed) {
            throw new ForbiddenException("Only the person who added or paid for an expense can " + verb + " it.");
        }
    }

    @Transactional
    public void delete(AppUser me, long groupId, long expenseId) {
        groups.requireMember(groupId, me.getId());
        Expense expense = find(groupId, expenseId);
        requireAuthorOrPayer(me, expense, "delete");
        expenses.delete(expense);
    }
}

package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.domain.Expense;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.ExpenseSplit;
import dev.bored.labs.expenses.domain.Settlement;
import dev.bored.labs.expenses.logic.Money;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.web.Dtos;
import dev.bored.labs.expenses.web.Dtos.ActivityDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The newest expenses and recorded payments across all of a person's groups, in one feed. */
@Service
public class ActivityService {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;

    private final GroupRepository groups;
    private final ExpenseRepository expenses;
    private final SettlementRepository settlements;

    public ActivityService(GroupRepository groups, ExpenseRepository expenses, SettlementRepository settlements) {
        this.groups = groups;
        this.expenses = expenses;
        this.settlements = settlements;
    }

    @Transactional(readOnly = true)
    public List<ActivityDto> recent(AppUser me, Integer requestedLimit) {
        int limit = requestedLimit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(MAX_LIMIT, requestedLimit));
        List<Long> groupIds = groups.findAllForUser(me.getId()).stream().map(ExpenseGroup::getId).toList();
        if (groupIds.isEmpty()) return List.of();

        // The newest `limit` of each kind is enough: the newest `limit` of the merged feed can't reach deeper than that.
        PageRequest page = PageRequest.of(0, limit);
        List<Item> items = new ArrayList<>();
        for (Expense e : expenses.findRecent(groupIds, page)) {
            items.add(new Item(e.getExpenseDate(), e.getCreatedAt(), e.getId(), 1, expense(me, e)));
        }
        for (Settlement s : settlements.findRecent(groupIds, page)) {
            items.add(new Item(s.getSettledOn(), s.getCreatedAt(), s.getId(), 0, payment(s)));
        }
        items.sort(Comparator.comparing(Item::date).thenComparing(Item::createdAt).thenComparing(Item::kind).thenComparing(Item::id).reversed());
        return items.stream().limit(limit).map(Item::dto).toList();
    }

    private record Item(LocalDate date, Instant createdAt, Long id, int kind, ActivityDto dto) {}

    private static ActivityDto expense(AppUser me, Expense e) {
        String currency = e.getGroup().getCurrency();
        long myShare = e.getSplits().stream().filter(s -> s.getUser().getId().equals(me.getId()))
                .mapToLong(ExpenseSplit::getOwedMinor).sum();
        boolean involved = myShare > 0 || e.getPaidBy().getId().equals(me.getId());
        long paid = e.getPaidBy().getId().equals(me.getId()) ? e.getAmountMinor() : 0L;
        BigDecimal position = involved ? Money.fromMinor(paid - myShare, currency) : null;
        return new ActivityDto("EXPENSE", e.getId(), e.getGroup().getId(), e.getGroup().getName(), currency, e.getDescription(),
                Money.fromMinor(e.getAmountMinor(), currency), Dtos.user(e.getCreatedBy()), Dtos.user(e.getPaidBy()), null,
                e.getExpenseDate(), e.getCreatedAt(), position);
    }

    private static ActivityDto payment(Settlement s) {
        String currency = s.getGroup().getCurrency();
        return new ActivityDto("PAYMENT", s.getId(), s.getGroup().getId(), s.getGroup().getName(), currency, null,
                Money.fromMinor(s.getAmountMinor(), currency), Dtos.user(s.getCreatedBy()), Dtos.user(s.getFromUser()),
                Dtos.user(s.getToUser()), s.getSettledOn(), s.getCreatedAt(), null);
    }
}

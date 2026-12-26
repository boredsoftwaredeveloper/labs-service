package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.expenses.logic.Cursor.Feed;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.ExpenseRepository.FeedExpense;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.repo.SettlementRepository.FeedPayment;
import dev.bored.labs.expenses.web.ExpenseDtos.ActivityItem;
import dev.bored.labs.expenses.web.ExpenseDtos.ActivityPage;
import dev.bored.labs.expenses.web.ExpenseDtos.ActivityType;
import dev.bored.labs.expenses.web.ExpenseDtos.PersonRef;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/**
 * The expenses and the payments of all of an account's groups in one list, newest first: by date, then by the time they
 * were created, then payments before expenses, then by id. Each kind is read with its own query, a page and one row
 * more of each, and the two are merged here; the rows are only ever those of the owner. Descriptions and amounts are
 * never logged.
 */
@Service
@RequiredArgsConstructor
public class ActivityService {

    /** An item with what it takes to put it in order and to name its place in a cursor. */
    private record Entry(int kind, long id, LocalDate date, Instant createdAt, ActivityItem item) {
    }

    private static final Comparator<Entry> NEWEST_FIRST = Comparator.comparing(Entry::date)
            .thenComparing(Entry::createdAt).thenComparingInt(Entry::kind).thenComparingLong(Entry::id).reversed();

    private final ExpenseRepository expenses;
    private final SettlementRepository settlements;

    public ActivityPage list(UUID sub, String before, Integer limit) {
        Feed position = Cursor.decodeFeed(before);
        int size = Cursor.pageSize(limit);
        List<Entry> entries = new ArrayList<>();
        expenses.findFeed(sub, position.at().day(), position.at().created(), position.idBound(Feed.EXPENSE),
                Limit.of(size + 1)).forEach(row -> entries.add(entry(row)));
        settlements.findFeed(sub, position.at().day(), position.at().created(), position.idBound(Feed.PAYMENT),
                Limit.of(size + 1)).forEach(row -> entries.add(entry(row)));
        entries.sort(NEWEST_FIRST);
        Cursor.Page<ActivityItem> page = Cursor.pageBy(entries, size,
                entry -> Cursor.encode(entry.date(), entry.createdAt(), entry.kind(), entry.id()), Entry::item);
        return new ActivityPage(page.items(), page.nextBefore());
    }

    private static Entry entry(FeedExpense row) {
        ActivityItem item = new ActivityItem(ActivityType.EXPENSE, row.publicId(), row.groupId(), row.groupName(),
                row.currency(), row.description(), row.amountMinor(), new PersonRef(row.payerId(), row.payerName()), null,
                row.date(), row.createdAt(), position(row));
        return new Entry(Feed.EXPENSE, row.id(), row.date(), row.createdAt(), item);
    }

    private static Entry entry(FeedPayment row) {
        ActivityItem item = new ActivityItem(ActivityType.PAYMENT, row.publicId(), row.groupId(), row.groupName(),
                row.currency(), null, row.amountMinor(), new PersonRef(row.fromId(), row.fromName()),
                new PersonRef(row.toId(), row.toName()), row.date(), row.createdAt(), null);
        return new Entry(Feed.PAYMENT, row.id(), row.date(), row.createdAt(), item);
    }

    /**
     * What an expense means for the owner: positive when the owner paid (what the others owe), negative when the owner
     * only takes part (what the owner owes), null when the owner is not involved.
     */
    private static Long position(FeedExpense row) {
        if (row.ownerPaid()) {
            return row.amountMinor() - (row.ownerShare() == null ? 0 : row.ownerShare());
        }
        return row.ownerShare() == null ? null : -row.ownerShare();
    }
}

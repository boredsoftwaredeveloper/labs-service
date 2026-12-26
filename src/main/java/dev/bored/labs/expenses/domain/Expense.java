package dev.bored.labs.expenses.domain;

import dev.bored.common.util.StringUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An expense of a group: who paid how much, on which date, and how it is divided. Who owes what is in its
 * {@link ExpenseSplit} rows. Like every entity it holds plain ids and no associations.
 *
 * <p>{@code version} is the counter the API returns and expects back on edits. It is counted up by {@link #replace}, on
 * every edit and also an identical one, and not by JPA: every write of an account runs under the account's lock, so
 * nobody else changes the expense between reading and writing it.</p>
 */
@Entity
@Table(schema = "expenses", name = "expense")
public class Expense {

    /** From a sequence that hands out 50 ids at a time, so that rows are inserted in batches (see V20261225_3). */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "expense_ids")
    @SequenceGenerator(name = "expense_ids", sequenceName = "expenses.expense_id_seq", allocationSize = 50)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "owner_sub", nullable = false, updatable = false)
    private UUID ownerSub;

    @Column(name = "group_id", nullable = false, updatable = false)
    private Long groupId;

    @Column(nullable = false, length = 100)
    private String description;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    /** The internal id of the person who paid: a member of the group. */
    @Column(name = "paid_by", nullable = false)
    private long paidBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_type", nullable = false, length = 10)
    private SplitType splitType;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Expense() {}

    public Expense(UUID ownerSub, Long groupId, String description, long amountMinor, long paidBy, SplitType splitType,
                   LocalDate expenseDate) {
        this.ownerSub = ownerSub;
        this.groupId = groupId;
        this.description = StringUtils.trimSafe(description);
        this.amountMinor = amountMinor;
        this.paidBy = paidBy;
        this.splitType = splitType;
        this.expenseDate = expenseDate;
    }

    /** Replaces everything the owner can edit and counts the version up, also when nothing changed. */
    public void replace(String description, long amountMinor, long paidBy, SplitType splitType, LocalDate expenseDate) {
        this.description = StringUtils.trimSafe(description);
        this.amountMinor = amountMinor;
        this.paidBy = paidBy;
        this.splitType = splitType;
        this.expenseDate = expenseDate;
        this.version++;
    }

    public Long getId() { return id; }
    public UUID getPublicId() { return publicId; }
    public Long getGroupId() { return groupId; }
    public String getDescription() { return description; }
    public long getAmountMinor() { return amountMinor; }
    public long getPaidBy() { return paidBy; }
    public SplitType getSplitType() { return splitType; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public long getVersion() { return version; }
}

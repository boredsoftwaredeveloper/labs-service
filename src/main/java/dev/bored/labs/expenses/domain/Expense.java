package dev.bored.labs.expenses.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(schema = "expenses", name = "expense")
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id")
    private ExpenseGroup expenseGroup;

    @Column(nullable = false, length = 200)
    private String description;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paid_by")
    private AppUser paidBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_type", nullable = false, length = 10)
    private SplitType splitType;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by")
    private AppUser createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "expense", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ExpenseSplit> splits = new ArrayList<>();

    protected Expense() {}

    public Expense(ExpenseGroup group, String description, long amountMinor, AppUser paidBy,
                   SplitType splitType, LocalDate expenseDate, AppUser createdBy) {
        this.expenseGroup = group;
        this.description = description;
        this.amountMinor = amountMinor;
        this.paidBy = paidBy;
        this.splitType = splitType;
        this.expenseDate = expenseDate;
        this.createdBy = createdBy;
    }

    public void addSplit(AppUser user, long owedMinor) {
        splits.add(new ExpenseSplit(this, user, owedMinor));
    }

    /** Replaces everything the person can edit. The splits are swapped by the caller through {@link #getSplits()}. */
    public void edit(String description, long amountMinor, AppUser paidBy, SplitType splitType, LocalDate expenseDate) {
        this.description = description;
        this.amountMinor = amountMinor;
        this.paidBy = paidBy;
        this.splitType = splitType;
        this.expenseDate = expenseDate;
    }

    public Long getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }
    public ExpenseGroup getGroup() { return expenseGroup; }
    public String getDescription() { return description; }
    public long getAmountMinor() { return amountMinor; }
    public AppUser getPaidBy() { return paidBy; }
    public SplitType getSplitType() { return splitType; }
    public LocalDate getExpenseDate() { return expenseDate; }
    public AppUser getCreatedBy() { return createdBy; }
    public List<ExpenseSplit> getSplits() { return splits; }
}

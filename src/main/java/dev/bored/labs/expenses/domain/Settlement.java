package dev.bored.labs.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/** A payment that already happened outside the app: "from paid to this much". */
@Entity
@Table(schema = "expenses", name = "settlement")
public class Settlement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id")
    private ExpenseGroup expenseGroup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_user")
    private AppUser fromUser;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_user")
    private AppUser toUser;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(name = "settled_on", nullable = false)
    private LocalDate settledOn;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by")
    private AppUser createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected Settlement() {}

    public Settlement(ExpenseGroup group, AppUser fromUser, AppUser toUser, long amountMinor,
                      LocalDate settledOn, AppUser createdBy) {
        this.expenseGroup = group;
        this.fromUser = fromUser;
        this.toUser = toUser;
        this.amountMinor = amountMinor;
        this.settledOn = settledOn;
        this.createdBy = createdBy;
    }

    public Long getId() { return id; }
    public AppUser getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
    public ExpenseGroup getGroup() { return expenseGroup; }
    public AppUser getFromUser() { return fromUser; }
    public AppUser getToUser() { return toUser; }
    public long getAmountMinor() { return amountMinor; }
    public LocalDate getSettledOn() { return settledOn; }
}

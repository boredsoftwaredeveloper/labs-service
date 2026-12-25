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

/** What one person owes the payer for one expense. */
@Entity
@Table(schema = "expenses", name = "expense_split")
public class ExpenseSplit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "expense_id")
    private Expense expense;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @Column(name = "owed_minor", nullable = false)
    private long owedMinor;

    protected ExpenseSplit() {}

    ExpenseSplit(Expense expense, AppUser user, long owedMinor) {
        this.expense = expense;
        this.user = user;
        this.owedMinor = owedMinor;
    }

    public Long getId() { return id; }
    public Expense getExpense() { return expense; }
    public AppUser getUser() { return user; }
    public long getOwedMinor() { return owedMinor; }
}

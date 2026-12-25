package dev.bored.labs.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * One participant of an expense: what the person owes the payer (the payer's own share included), the value that was
 * sent for the person and the person's place in the list that was sent. The key is assigned, so the entity says when it
 * is new: otherwise {@code save} would select each row first, and the splits of an expense could not be inserted in one
 * batch.
 */
@Entity
@Table(schema = "expenses", name = "expense_split")
@IdClass(ExpenseSplitId.class)
public class ExpenseSplit implements Persistable<ExpenseSplitId> {

    @Id
    @Column(name = "expense_id", nullable = false, updatable = false)
    private Long expenseId;

    @Id
    @Column(name = "person_id", nullable = false, updatable = false)
    private Long personId;

    @Column(name = "owner_sub", nullable = false, updatable = false)
    private UUID ownerSub;

    @Column(name = "group_id", nullable = false, updatable = false)
    private Long groupId;

    @Column(name = "owed_minor", nullable = false)
    private long owedMinor;

    /** The value that was sent: an amount, basis points or a share count; null for an equal split. */
    @Column(name = "split_value")
    private Long splitValue;

    /** Where the person stood in the list that was sent, from 0; it breaks the ties of the rounding. */
    @Column(nullable = false)
    private short position;

    @Transient
    private boolean isNew = true;

    protected ExpenseSplit() {}

    public ExpenseSplit(UUID ownerSub, Long groupId, Long expenseId, Long personId, long owedMinor, Long splitValue,
                        int position) {
        this.ownerSub = ownerSub;
        this.groupId = groupId;
        this.expenseId = expenseId;
        this.personId = personId;
        this.owedMinor = owedMinor;
        this.splitValue = splitValue;
        this.position = (short) position;
    }

    /** Replaces what an edit can change for a participant that stays in the expense. */
    public void change(long owedMinor, Long splitValue, int position) {
        this.owedMinor = owedMinor;
        this.splitValue = splitValue;
        this.position = (short) position;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public ExpenseSplitId getId() { return new ExpenseSplitId(expenseId, personId); }

    @Override
    public boolean isNew() { return isNew; }

    public Long getPersonId() { return personId; }
    public long getOwedMinor() { return owedMinor; }
    public Long getSplitValue() { return splitValue; }
    public int getPosition() { return position; }
}

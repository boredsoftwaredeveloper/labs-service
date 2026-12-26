package dev.bored.labs.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Synchronize;

/**
 * The net balance of a member in a group, one row of the {@code member_net} view: positive means the person is owed,
 * negative means the person owes. The view is the one definition of who owes what, so every balance is read from it.
 * Members with no activity have no row.
 *
 * <p>The view is read-only, and it is synchronised with the tables it is made of: a query that reads it first flushes the
 * expenses and payments that are still waiting in the session, so a balance read in the transaction that changed them is
 * not stale.</p>
 */
@Entity
@Immutable
@Table(schema = "expenses", name = "member_net")
@Synchronize(value = {"expenses.expense", "expenses.expense_split", "expenses.settlement"}, logical = false)
@IdClass(MemberNetId.class)
public class MemberNet {

    @Id
    @Column(name = "group_id")
    private Long groupId;

    @Id
    @Column(name = "person_id")
    private Long personId;

    @Column(name = "owner_sub")
    private UUID ownerSub;

    @Column(name = "net_minor")
    private long netMinor;

    protected MemberNet() {}

    public long getNetMinor() { return netMinor; }
}

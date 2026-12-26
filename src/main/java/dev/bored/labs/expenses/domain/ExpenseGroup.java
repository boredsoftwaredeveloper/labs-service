package dev.bored.labs.expenses.domain;

import dev.bored.common.util.StringUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * A group of the owner's people that share expenses in one currency. {@code version} is the optimistic-lock counter the
 * API returns and expects back on edits; adding or removing members does not change it.
 */
@Entity
@Table(schema = "expenses", name = "expense_group")
public class ExpenseGroup {

    /** From a sequence that hands out 50 ids at a time, so that rows are inserted in batches (see V20261225_3). */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "group_ids")
    @SequenceGenerator(name = "group_ids", sequenceName = "expenses.expense_group_id_seq", allocationSize = 50)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "owner_sub", nullable = false, updatable = false)
    private UUID ownerSub;

    @Column(nullable = false, length = 60)
    private String name;

    /** ISO 4217 code. Every amount in the group is in this one currency. */
    @Column(nullable = false, length = 3)
    private String currency;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected ExpenseGroup() {}

    public ExpenseGroup(UUID ownerSub, String name, String currency) {
        this.ownerSub = ownerSub;
        this.name = StringUtils.trimSafe(name);
        this.currency = currency;
    }

    public void update(String name, String currency) {
        this.name = StringUtils.trimSafe(name);
        this.currency = currency;
    }

    public Long getId() { return id; }
    public UUID getPublicId() { return publicId; }
    public String getName() { return name; }
    public String getCurrency() { return currency; }
    public long getVersion() { return version; }
}

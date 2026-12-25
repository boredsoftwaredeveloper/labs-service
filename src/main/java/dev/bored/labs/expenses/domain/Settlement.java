package dev.bored.labs.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A payment that already happened between two members of a group. It cannot be edited: a wrong one is deleted and a new
 * one recorded.
 */
@Entity
@Table(schema = "expenses", name = "settlement")
public class Settlement {

    /** From a sequence that hands out 50 ids at a time, so that rows are inserted in batches (see V20261225_3). */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "settlement_ids")
    @SequenceGenerator(name = "settlement_ids", sequenceName = "expenses.settlement_id_seq", allocationSize = 50)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "owner_sub", nullable = false, updatable = false)
    private UUID ownerSub;

    @Column(name = "group_id", nullable = false, updatable = false)
    private Long groupId;

    /** The internal id of the member who paid. */
    @Column(name = "from_person", nullable = false, updatable = false)
    private long fromPerson;

    /** The internal id of the member who received the payment. */
    @Column(name = "to_person", nullable = false, updatable = false)
    private long toPerson;

    @Column(name = "amount_minor", nullable = false, updatable = false)
    private long amountMinor;

    @Column(name = "settled_on", nullable = false, updatable = false)
    private LocalDate settledOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Settlement() {}

    public Settlement(UUID ownerSub, Long groupId, long fromPerson, long toPerson, long amountMinor, LocalDate settledOn) {
        this.ownerSub = ownerSub;
        this.groupId = groupId;
        this.fromPerson = fromPerson;
        this.toPerson = toPerson;
        this.amountMinor = amountMinor;
        this.settledOn = settledOn;
    }

    public Long getId() { return id; }
    public UUID getPublicId() { return publicId; }
    public Long getGroupId() { return groupId; }
    public long getFromPerson() { return fromPerson; }
    public long getToPerson() { return toPerson; }
    public long getAmountMinor() { return amountMinor; }
    public LocalDate getSettledOn() { return settledOn; }
}

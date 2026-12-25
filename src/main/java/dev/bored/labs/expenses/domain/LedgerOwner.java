package dev.bored.labs.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * One account that has used the app, keyed by the token's {@code sub}. It is the parent of everything the account owns
 * and the row that writes lock, so two requests of one account cannot both pass a count limit. The id is assigned, so
 * the entity says when it is new: otherwise {@code save} would select the row first.
 */
@Entity
@Table(schema = "expenses", name = "ledger_owner")
public class LedgerOwner implements Persistable<UUID> {

    @Id
    @Column(name = "owner_sub", nullable = false, updatable = false)
    private UUID ownerSub;

    @Column(name = "default_currency", length = 3)
    private String defaultCurrency;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Transient
    private boolean isNew = true;

    protected LedgerOwner() {}

    public LedgerOwner(UUID ownerSub) {
        this.ownerSub = ownerSub;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return ownerSub; }

    @Override
    public boolean isNew() { return isNew; }

    public String getDefaultCurrency() { return defaultCurrency; }
    public void setDefaultCurrency(String defaultCurrency) { this.defaultCurrency = defaultCurrency; }
}

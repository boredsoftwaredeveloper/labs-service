package dev.bored.labs.expenses.domain;

import dev.bored.common.util.StringUtils;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * One of an account's own people: a name and an optional contact email. The owner's own record is the one with
 * {@code self} set. The bigint id never leaves the service; callers see {@code publicId}.
 */
@Entity
@Table(schema = "expenses", name = "person")
public class Person {

    /** The label the owner's own record starts with. */
    public static final String SELF_LABEL = "You";

    /** From a sequence that hands out 50 ids at a time, so that rows are inserted in batches (see V20261225_3). */
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "person_ids")
    @SequenceGenerator(name = "person_ids", sequenceName = "expenses.person_id_seq", allocationSize = 50)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "owner_sub", nullable = false, updatable = false)
    private UUID ownerSub;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(length = 254)
    private String email;

    @Column(name = "is_self", nullable = false, updatable = false)
    private boolean self;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected Person() {}

    private Person(UUID ownerSub, String name, String email, boolean self) {
        this.ownerSub = ownerSub;
        this.name = StringUtils.trimSafe(name);
        this.email = normalise(email);
        this.self = self;
    }

    /** A person the owner adds to the address book. */
    public static Person of(UUID ownerSub, String name, String email) {
        return new Person(ownerSub, name, email, false);
    }

    /** The owner's own record, created with the account. */
    public static Person self(UUID ownerSub) {
        return new Person(ownerSub, SELF_LABEL, null, true);
    }

    public void rename(String name) {
        this.name = StringUtils.trimSafe(name);
    }

    /** Sets the contact email, or removes it when {@code email} is null. */
    public void changeEmail(String email) {
        this.email = normalise(email);
    }

    private static String normalise(String email) {
        String trimmed = StringUtils.trimSafe(email);
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    public Long getId() { return id; }
    public UUID getPublicId() { return publicId; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public boolean isSelf() { return self; }
}

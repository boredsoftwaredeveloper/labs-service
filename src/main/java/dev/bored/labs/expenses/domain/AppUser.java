package dev.bored.labs.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** A person, identified by email. Created on first mention (invited) or first sign-in (registered). */
@Entity
@Table(schema = "expenses", name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 320)
    private String email;

    @Column(name = "display_name", length = 200)
    private String displayName;

    @Column(nullable = false)
    private boolean registered;

    /** True once the person has chosen their own display name, so a sign-in token's name no longer overwrites it. */
    @Column(name = "name_customised", nullable = false, columnDefinition = "boolean default false")
    private boolean nameCustomised;

    /** ISO 4217 code pre-selected when this person creates a group. Null means "use the portal's default". */
    @Column(name = "default_currency", length = 3)
    private String defaultCurrency;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected AppUser() {}

    public AppUser(String email, String displayName, boolean registered) {
        this.email = email;
        this.displayName = displayName;
        this.registered = registered;
    }

    public Long getId() { return id; }
    public String getEmail() { return email; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public boolean isNameCustomised() { return nameCustomised; }
    public void setNameCustomised(boolean nameCustomised) { this.nameCustomised = nameCustomised; }
    public String getDefaultCurrency() { return defaultCurrency; }
    public void setDefaultCurrency(String defaultCurrency) { this.defaultCurrency = defaultCurrency; }
    public boolean isRegistered() { return registered; }
    public void setRegistered(boolean registered) { this.registered = registered; }

    // Identity is the database id, so the same person is equal whether it came from a proxy, a detached copy or a session.
    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof AppUser other && getId() != null && getId().equals(other.getId()));
    }

    @Override
    public int hashCode() {
        return AppUser.class.hashCode();
    }
}

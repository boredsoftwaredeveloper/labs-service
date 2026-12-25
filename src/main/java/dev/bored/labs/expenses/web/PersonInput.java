package dev.bored.labs.expenses.web;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The body of {@code POST /people} and {@code PUT /people/{personId}}.
 *
 * <p>The server never returns a full address, so a client cannot send back what it read. {@code email} therefore
 * has three meanings, and the setter records which one it was: left out keeps the stored address, {@code null} removes
 * it, a string sets or replaces it. A record cannot tell a missing property from a null one.</p>
 */
public class PersonInput {

    @NotNull
    @Size(min = 1, max = 60)
    @Pattern(regexp = Dtos.PLAIN_TEXT, message = Dtos.PLAIN_TEXT_MESSAGE)
    private String name;

    @Size(min = 3, max = 254)
    @Email(message = "must be a valid email address")
    private String email;

    @JsonIgnore
    private boolean emailPresent;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
        this.emailPresent = true;
    }

    /** True when the request had an {@code email} property, null or not. */
    @JsonIgnore
    public boolean isEmailPresent() {
        return emailPresent;
    }
}

package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.logic.Money;
import dev.bored.labs.expenses.repo.UserRepository;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
public class UserService {

    private final UserRepository users;
    private final UserCreator creator;

    public UserService(UserRepository users, UserCreator creator) {
        this.users = users;
        this.creator = creator;
    }

    /** Emails are the identity, so they are compared trimmed and lower-cased. */
    public static String normalize(String email) {
        if (email == null || email.isBlank()) {
            throw new InvalidRequestException("An email address is required.");
        }
        String e = email.trim().toLowerCase(Locale.ROOT);
        if (e.length() > 320 || !e.contains("@")) {
            throw new InvalidRequestException("“" + email.trim() + "” isn’t a valid email address.");
        }
        return e;
    }

    /**
     * Finds the person with this email, creating them if needed.
     * {@code registered=true} means they are the one signed in right now; it turns an invited placeholder into a full user.
     */
    public AppUser findOrCreate(String email, String displayName, boolean registered) {
        String normalized = normalize(email);
        AppUser user = users.findByEmail(normalized).orElse(null);
        if (user == null) {
            try {
                creator.create(normalized, clip(displayName), registered);
            } catch (DataIntegrityViolationException lostRace) {
                // The app fires several requests at once on first load; someone else inserted this email first.
            }
            user = users.findByEmail(normalized).orElseThrow();
        }

        boolean changed = false;
        if (registered && !user.isRegistered()) {
            user.setRegistered(true);
            changed = true;
        }
        String name = clip(displayName);
        if (registered && name != null && !user.isNameCustomised() && !name.equals(user.getDisplayName())) {
            user.setDisplayName(name);
            changed = true;
        }
        return changed ? users.save(user) : user;
    }

    /**
     * Changes what the signed-in person chose for themselves. A null field is left alone. A blank display name hands the
     * name back to the portal's sign-in token. The currency must be a real ISO 4217 code.
     */
    public AppUser updateProfile(AppUser me, String displayName, String defaultCurrency) {
        if (displayName != null) {
            String name = clip(displayName);
            me.setDisplayName(name);
            me.setNameCustomised(name != null);
        }
        if (defaultCurrency != null) {
            String code = defaultCurrency.trim().toUpperCase(Locale.ROOT);
            Money.digits(code); // rejects unknown currency codes
            me.setDefaultCurrency(code);
        }
        return users.save(me);
    }

    private static String clip(String name) {
        if (name == null || name.isBlank()) return null;
        String n = name.trim();
        return n.length() > 200 ? n.substring(0, 200) : n;
    }
}

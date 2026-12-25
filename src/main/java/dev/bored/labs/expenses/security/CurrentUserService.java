package dev.bored.labs.expenses.security;

import dev.bored.labs.common.security.JwtIdentity;
import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.service.UserService;
import org.springframework.stereotype.Service;

/** Maps the verified token to the expenses feature's own user record, created on first sight. */
@Service
public class CurrentUserService {

    private final UserService users;

    public CurrentUserService(UserService users) {
        this.users = users;
    }

    public AppUser require() {
        JwtIdentity who = JwtIdentity.current();
        return users.findOrCreate(who.email(), who.name(), true);
    }
}

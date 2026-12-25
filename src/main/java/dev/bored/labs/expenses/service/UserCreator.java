package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.repo.UserRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Separate bean so the insert gets its own transaction: a duplicate-email failure then can't poison the caller's. */
@Component
class UserCreator {

    private final UserRepository users;

    UserCreator(UserRepository users) {
        this.users = users;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AppUser create(String email, String displayName, boolean registered) {
        return users.saveAndFlush(new AppUser(email, displayName, registered));
    }
}

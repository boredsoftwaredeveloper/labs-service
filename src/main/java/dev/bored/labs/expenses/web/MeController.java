package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.security.CurrentUserService;
import dev.bored.labs.expenses.service.UserService;
import dev.bored.labs.expenses.web.Dtos.MeDto;
import dev.bored.labs.expenses.web.Dtos.UpdateMeRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/me")
public class MeController {

    private final CurrentUserService currentUser;
    private final UserService users;

    public MeController(CurrentUserService currentUser, UserService users) {
        this.currentUser = currentUser;
        this.users = users;
    }

    @GetMapping
    public MeDto me() {
        return Dtos.me(currentUser.require());
    }

    /** Change your display name and/or default currency. Omitted fields are left as they are. */
    @PatchMapping
    public MeDto update(@Valid @RequestBody UpdateMeRequest request) {
        return Dtos.me(users.updateProfile(currentUser.require(), request.displayName(), request.defaultCurrency()));
    }
}

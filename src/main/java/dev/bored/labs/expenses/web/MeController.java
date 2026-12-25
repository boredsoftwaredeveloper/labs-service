package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.ProfileService;
import dev.bored.labs.expenses.web.Dtos.MeDto;
import dev.bored.labs.expenses.web.Dtos.MeUpdateRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/me")
@RequiredArgsConstructor
public class MeController {

    private final ProfileService profile;

    @GetMapping
    public MeDto get() {
        return profile.me(Caller.current().sub());
    }

    @PutMapping
    public MeDto update(@Valid @RequestBody MeUpdateRequest request) {
        return profile.update(Caller.current().sub(), request);
    }
}

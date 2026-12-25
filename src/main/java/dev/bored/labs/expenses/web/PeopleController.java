package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.PeopleService;
import dev.bored.labs.expenses.web.Dtos.PeopleBalancesDto;
import dev.bored.labs.expenses.web.Dtos.PersonDto;
import dev.bored.labs.expenses.web.Dtos.PersonPage;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/people")
@RequiredArgsConstructor
public class PeopleController {

    private final PeopleService people;

    @GetMapping
    public PersonPage list(@RequestParam(required = false) Integer limit, @RequestParam(required = false) String before) {
        return people.list(Caller.current().sub(), before, limit);
    }

    @GetMapping("/balances")
    public PeopleBalancesDto balances() {
        return people.balances(Caller.current().sub());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonDto create(@Valid @RequestBody PersonInput input) {
        return people.create(Caller.current().sub(), input);
    }

    @PutMapping("/{personId}")
    public PersonDto update(@PathVariable UUID personId, @Valid @RequestBody PersonInput input) {
        return people.update(Caller.current().sub(), personId, input);
    }

    @DeleteMapping("/{personId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID personId) {
        people.delete(Caller.current().sub(), personId);
    }
}

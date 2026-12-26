package dev.bored.labs.expenses.web;

import dev.bored.labs.common.security.Caller;
import dev.bored.labs.expenses.service.BalanceService;
import dev.bored.labs.expenses.service.GroupService;
import dev.bored.labs.expenses.web.Dtos.GroupCreateRequest;
import dev.bored.labs.expenses.web.Dtos.GroupDetailDto;
import dev.bored.labs.expenses.web.Dtos.GroupPage;
import dev.bored.labs.expenses.web.Dtos.GroupUpdateRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.GroupBalancesDto;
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
@RequestMapping("/api/v1/expenses/groups")
@RequiredArgsConstructor
public class GroupController {

    private final GroupService groups;
    private final BalanceService balances;

    @GetMapping
    public GroupPage list(@RequestParam(required = false) Integer limit, @RequestParam(required = false) String before) {
        return groups.list(Caller.current().sub(), before, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupDetailDto create(@Valid @RequestBody GroupCreateRequest request) {
        return groups.create(Caller.current().sub(), request);
    }

    @GetMapping("/{groupId}")
    public GroupDetailDto get(@PathVariable UUID groupId) {
        return groups.get(Caller.current().sub(), groupId);
    }

    @GetMapping("/{groupId}/balances")
    public GroupBalancesDto balances(@PathVariable UUID groupId) {
        return balances.balances(Caller.current().sub(), groupId);
    }

    @PutMapping("/{groupId}")
    public GroupDetailDto update(@PathVariable UUID groupId, @Valid @RequestBody GroupUpdateRequest request) {
        return groups.update(Caller.current().sub(), groupId, request);
    }

    @DeleteMapping("/{groupId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID groupId, @RequestParam(defaultValue = "false") boolean force) {
        groups.delete(Caller.current().sub(), groupId, force);
    }

    @PutMapping("/{groupId}/members/{personId}")
    public GroupDetailDto addMember(@PathVariable UUID groupId, @PathVariable UUID personId) {
        return groups.addMember(Caller.current().sub(), groupId, personId);
    }

    @DeleteMapping("/{groupId}/members/{personId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable UUID groupId, @PathVariable UUID personId) {
        groups.removeMember(Caller.current().sub(), groupId, personId);
    }
}

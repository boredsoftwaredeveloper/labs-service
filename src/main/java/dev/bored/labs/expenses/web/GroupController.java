package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.security.CurrentUserService;
import dev.bored.labs.expenses.service.GroupService;
import dev.bored.labs.expenses.web.Dtos.AddMemberRequest;
import dev.bored.labs.expenses.web.Dtos.BalancesDto;
import dev.bored.labs.expenses.web.Dtos.CreateGroupRequest;
import dev.bored.labs.expenses.web.Dtos.GroupDetailDto;
import dev.bored.labs.expenses.web.Dtos.GroupSummaryDto;
import dev.bored.labs.expenses.web.Dtos.UpdateGroupRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/expenses/groups")
public class GroupController {

    private final GroupService groups;
    private final CurrentUserService currentUser;

    public GroupController(GroupService groups, CurrentUserService currentUser) {
        this.groups = groups;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<GroupSummaryDto> list() {
        return groups.list(currentUser.require());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupDetailDto create(@Valid @RequestBody CreateGroupRequest request) {
        return groups.create(currentUser.require(), request);
    }

    @GetMapping("/{groupId}")
    public GroupDetailDto get(@PathVariable long groupId) {
        return groups.get(currentUser.require(), groupId);
    }

    /** Rename the group, or change its currency while it has no expenses or payments. */
    @PatchMapping("/{groupId}")
    public GroupDetailDto update(@PathVariable long groupId, @Valid @RequestBody UpdateGroupRequest request) {
        return groups.update(currentUser.require(), groupId, request);
    }

    /** Creator only. Refuses unless settled up, unless {@code force=true}. Erases the group's expenses and payments. */
    @DeleteMapping("/{groupId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long groupId, @RequestParam(defaultValue = "false") boolean force) {
        groups.delete(currentUser.require(), groupId, force);
    }

    /** Leave the group (your own id), or remove someone (creator only). They must be settled up. */
    @DeleteMapping("/{groupId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable long groupId, @PathVariable long userId) {
        groups.removeMember(currentUser.require(), groupId, userId);
    }

    @PostMapping("/{groupId}/members")
    public GroupDetailDto addMember(@PathVariable long groupId, @Valid @RequestBody AddMemberRequest request) {
        return groups.addMember(currentUser.require(), groupId, request);
    }

    /** Net balances plus the minimal ("simplified") and pairwise ("original") ways to settle them. */
    @GetMapping("/{groupId}/balances")
    public BalancesDto balances(@PathVariable long groupId) {
        return groups.balances(currentUser.require(), groupId);
    }
}

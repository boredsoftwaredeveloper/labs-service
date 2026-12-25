package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.common.exception.ForbiddenException;
import dev.bored.common.exception.NotFoundException;
import dev.bored.common.exception.InvalidRequestException;
import dev.bored.labs.expenses.logic.Money;
import dev.bored.labs.expenses.logic.Transfer;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.web.Dtos;
import dev.bored.labs.expenses.web.Dtos.AddMemberRequest;
import dev.bored.labs.expenses.web.Dtos.BalanceDto;
import dev.bored.labs.expenses.web.Dtos.BalancesDto;
import dev.bored.labs.expenses.web.Dtos.CreateGroupRequest;
import dev.bored.labs.expenses.web.Dtos.GroupDetailDto;
import dev.bored.labs.expenses.web.Dtos.GroupSummaryDto;
import dev.bored.labs.expenses.web.Dtos.UpdateGroupRequest;
import dev.bored.labs.expenses.web.Dtos.TransferDto;
import dev.bored.labs.expenses.web.Dtos.UserDto;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GroupService {

    private final GroupRepository groups;
    private final UserService users;
    private final BalanceService balances;
    private final ExpenseRepository expenses;
    private final SettlementRepository settlements;

    public GroupService(GroupRepository groups, UserService users, BalanceService balances,
                        ExpenseRepository expenses, SettlementRepository settlements) {
        this.groups = groups;
        this.users = users;
        this.balances = balances;
        this.expenses = expenses;
        this.settlements = settlements;
    }

    @Transactional(readOnly = true)
    public List<GroupSummaryDto> list(AppUser me) {
        return groups.findAllForUser(me.getId()).stream()
                .map(g -> new GroupSummaryDto(g.getId(), g.getName(), g.getCurrency(), g.getMembers().size(),
                        Money.fromMinor(balances.netBalances(g).getOrDefault(me.getId(), 0L), g.getCurrency())))
                .toList();
    }

    @Transactional
    public GroupDetailDto create(AppUser me, CreateGroupRequest req) {
        String currency = req.currency().trim().toUpperCase(Locale.ROOT);
        Money.digits(currency); // rejects unknown currency codes
        String name = req.name().trim();
        if (name.isEmpty()) {
            throw new InvalidRequestException("Give the group a name.");
        }
        ExpenseGroup group = new ExpenseGroup(name, currency, me);
        group.getMembers().add(me);
        if (req.memberEmails() != null) {
            for (String email : req.memberEmails()) {
                group.getMembers().add(users.findOrCreate(email, null, false));
            }
        }
        return detail(groups.save(group));
    }

    @Transactional(readOnly = true)
    public GroupDetailDto get(AppUser me, long groupId) {
        return detail(requireMember(groupId, me.getId()));
    }

    @Transactional
    public GroupDetailDto addMember(AppUser me, long groupId, AddMemberRequest req) {
        ExpenseGroup group = requireMember(groupId, me.getId());
        group.getMembers().add(users.findOrCreate(req.email(), null, false)); // adding an existing member is a no-op
        return detail(group);
    }

    /** Rename a group, or change its currency while it has no money in it (changing it later would silently re-label amounts). */
    @Transactional
    public GroupDetailDto update(AppUser me, long groupId, UpdateGroupRequest req) {
        ExpenseGroup group = requireMember(groupId, me.getId());
        if (req.name() != null) {
            String name = req.name().trim();
            if (name.isEmpty()) {
                throw new InvalidRequestException("Give the group a name.");
            }
            group.setName(name);
        }
        if (req.currency() != null) {
            String currency = req.currency().trim().toUpperCase(Locale.ROOT);
            Money.digits(currency); // rejects unknown currency codes
            if (!currency.equals(group.getCurrency())) {
                if (expenses.existsByExpenseGroupId(groupId) || settlements.existsByExpenseGroupId(groupId)) {
                    throw new InvalidRequestException(
                            "The currency can’t change once the group has expenses or payments. Create a new group instead.");
                }
                group.setCurrency(currency);
            }
        }
        return detail(group);
    }

    /**
     * Takes a person out of the group: yourself (leave), or anyone if you created the group. They must be settled up, because
     * balances are worked out from the group's members and an outstanding debt would otherwise disappear from view.
     */
    @Transactional
    public void removeMember(AppUser me, long groupId, long userId) {
        ExpenseGroup group = requireMember(groupId, me.getId());
        AppUser target = group.getMembers().stream().filter(m -> m.getId().equals(userId)).findFirst()
                .orElseThrow(() -> new NotFoundException("That person isn’t in this group."));
        boolean self = target.getId().equals(me.getId());
        if (!self && !group.getCreatedBy().getId().equals(me.getId())) {
            throw new ForbiddenException("Only the person who created the group can remove others. You can leave the group yourself.");
        }
        if (group.getMembers().size() <= 1) {
            throw new InvalidRequestException("You’re the only person in this group. Delete the group instead.");
        }
        // Not just a zero total: "A owes R, R owes B" nets R to zero but still leaves R tied up in two debts.
        boolean tiedUp = balances.compute(group).original().stream().anyMatch(t -> t.from() == userId || t.to() == userId);
        if (tiedUp) {
            String name = target.getDisplayName() != null && !target.getDisplayName().isBlank() ? target.getDisplayName() : target.getEmail();
            throw new InvalidRequestException((self ? "You still owe or are owed" : name + " still owes or is owed")
                    + " money in this group. Record the payments first, then " + (self ? "leave" : "remove them") + ".");
        }
        group.getMembers().remove(target);
    }

    /** Only the creator can delete a group, and only when it is settled up unless {@code force} says they mean it. */
    @Transactional
    public void delete(AppUser me, long groupId, boolean force) {
        ExpenseGroup group = requireMember(groupId, me.getId());
        if (!group.getCreatedBy().getId().equals(me.getId())) {
            throw new ForbiddenException("Only the person who created the group can delete it.");
        }
        if (!force && balances.netBalances(group).values().stream().anyMatch(v -> v != 0)) {
            throw new InvalidRequestException(
                    "This group isn’t settled up. Record the payments first, or delete it anyway to erase its history.");
        }
        settlements.deleteByExpenseGroupId(groupId);
        expenses.deleteByExpenseGroupId(groupId);
        groups.delete(group);
    }

    @Transactional(readOnly = true)
    public BalancesDto balances(AppUser me, long groupId) {
        ExpenseGroup group = requireMember(groupId, me.getId());
        BalanceService.Result result = balances.compute(group);
        String currency = group.getCurrency();

        Map<Long, AppUser> byId = new HashMap<>();
        group.getMembers().forEach(m -> byId.put(m.getId(), m));

        List<BalanceDto> rows = group.getMembers().stream().sorted(Dtos.BY_NAME)
                .map(m -> new BalanceDto(Dtos.user(m), Money.fromMinor(result.net().getOrDefault(m.getId(), 0L), currency)))
                .toList();
        return new BalancesDto(currency, rows,
                transfers(result.simplified(), byId, currency), transfers(result.original(), byId, currency));
    }

    /** Group if it exists and the person belongs to it. Otherwise "not found", so outsiders can't probe for group ids. */
    @Transactional(readOnly = true)
    public ExpenseGroup requireMember(long groupId, long userId) {
        ExpenseGroup group = groups.findById(groupId).orElseThrow(() -> new NotFoundException("That group doesn’t exist."));
        if (!groups.isMember(groupId, userId)) {
            throw new NotFoundException("That group doesn’t exist.");
        }
        return group;
    }

    /** Group members keyed by lower-case email, for resolving "paid by" and "split with" addresses. */
    public Map<String, AppUser> membersByEmail(ExpenseGroup group) {
        Map<String, AppUser> map = new HashMap<>();
        group.getMembers().forEach(m -> map.put(m.getEmail(), m));
        return map;
    }

    /** Resolves an email to a member of the group, with a message that tells the user how to fix it. */
    public AppUser memberOrFail(Map<String, AppUser> members, String email) {
        String normalized = UserService.normalize(email);
        AppUser member = members.get(normalized);
        if (member == null) {
            throw new InvalidRequestException(normalized + " isn’t in this group yet. Add them to the group first.");
        }
        return member;
    }

    private GroupDetailDto detail(ExpenseGroup g) {
        List<UserDto> members = g.getMembers().stream().sorted(Dtos.BY_NAME).map(Dtos::user).toList();
        return new GroupDetailDto(g.getId(), g.getName(), g.getCurrency(), members, Dtos.user(g.getCreatedBy()));
    }

    private static List<TransferDto> transfers(List<Transfer> list, Map<Long, AppUser> byId, String currency) {
        return list.stream()
                .map(t -> new TransferDto(Dtos.user(byId.get(t.from())), Dtos.user(byId.get(t.to())),
                        Money.fromMinor(t.amountMinor(), currency)))
                .toList();
    }
}

package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.GroupMember;
import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.logic.Currencies;
import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.ExpenseSplitRepository;
import dev.bored.labs.expenses.repo.GroupMemberRepository;
import dev.bored.labs.expenses.repo.GroupMemberRepository.MemberRow;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.GroupRepository.GroupRow;
import dev.bored.labs.expenses.repo.MemberNetRepository;
import dev.bored.labs.expenses.repo.PersonRepository;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.web.Dtos.GroupCreateRequest;
import dev.bored.labs.expenses.web.Dtos.GroupDetailDto;
import dev.bored.labs.expenses.web.Dtos.GroupPage;
import dev.bored.labs.expenses.web.Dtos.GroupSummaryDto;
import dev.bored.labs.expenses.web.Dtos.GroupUpdateRequest;
import dev.bored.labs.expenses.web.Dtos.MemberDto;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;

/**
 * Groups and their members. A group and a person are only ever found through the owner, so another account's id is
 * answered like an unknown one. Writes run under the account's ledger lock.
 */
@Service
@RequiredArgsConstructor
public class GroupService {

    private final LedgerOwners ledger;
    private final GroupRepository groups;
    private final PersonRepository people;
    private final GroupMemberRepository members;
    private final MemberNetRepository memberNets;
    private final ExpenseRepository expenses;
    private final ExpenseSplitRepository splits;
    private final SettlementRepository settlements;
    private final Limits limits;

    /** A page of group summaries, newest first. */
    public GroupPage list(UUID sub, String before, Integer limit) {
        long beforeId = Cursor.decode(before);
        int size = Cursor.pageSize(limit);
        Cursor.Page<GroupSummaryDto> page = Cursor.page(groups.findPage(sub, beforeId, Limit.of(size + 1)), size,
                GroupRow::id, GroupService::summary);
        return new GroupPage(page.items(), page.nextBefore());
    }

    public GroupDetailDto get(UUID sub, UUID groupId) {
        ExpenseGroup group = groups.findByOwnerSubAndPublicId(sub, groupId).orElseThrow(Problems::groupNotFound);
        return detail(group, members.findMembers(sub, group.getId()));
    }

    /** Creates the group with the owner's own person and the listed people as members. */
    public GroupDetailDto create(UUID sub, GroupCreateRequest request) {
        String currency = Currencies.require(request.currency());
        List<UUID> wanted = request.memberIds() == null ? List.of() : request.memberIds();
        return ledger.write(sub, owner -> {
            if (groups.countByOwnerSub(sub) >= limits.groups()) {
                throw Problems.groupsLimit(limits.groups());
            }
            Person self = people.findByOwnerSubAndSelfTrue(sub).orElseThrow();
            List<UUID> otherIds = new LinkedHashSet<>(wanted).stream().filter(id -> !id.equals(self.getPublicId())).toList();
            List<Person> others = otherIds.isEmpty() ? List.of() : people.findAllByOwnerSubAndPublicIdIn(sub, otherIds);
            if (others.size() != otherIds.size()) {
                throw Problems.personNotFound();
            }
            if (others.size() + 1 > limits.membersPerGroup()) {
                throw Problems.membersLimit(limits.membersPerGroup());
            }
            ExpenseGroup group = groups.save(new ExpenseGroup(sub, request.name(), currency));
            List<Person> everyone = new ArrayList<>(others);
            everyone.add(self);
            everyone.sort(Comparator.comparingLong(Person::getId));
            members.saveAll(everyone.stream().map(person -> new GroupMember(sub, group.getId(), person.getId())).toList());
            return detail(group, everyone.stream()
                    .map(person -> new MemberRow(person.getId(), person.getPublicId(), person.getName(), person.isSelf(), 0))
                    .toList());
        });
    }

    /** Replaces the name and the currency; the currency is locked once the group has expenses or settlements. */
    public GroupDetailDto update(UUID sub, UUID groupId, GroupUpdateRequest request) {
        String currency = Currencies.require(request.currency());
        return ledger.write(sub, owner -> {
            ExpenseGroup group = groups.findByOwnerSubAndPublicId(sub, groupId).orElseThrow(Problems::groupNotFound);
            if (group.getVersion() != request.version()) {
                throw Problems.staleVersion();
            }
            if (!group.getCurrency().equals(currency) && hasExpensesOrSettlements(sub, group.getId())) {
                throw Problems.currencyLocked();
            }
            List<MemberRow> memberRows = members.findMembers(sub, group.getId());
            group.update(request.name(), currency);
            groups.saveAndFlush(group);
            return detail(group, memberRows);
        });
    }

    /** Deletes the group with everything in it; without {@code force} only when it is settled up. */
    public void delete(UUID sub, UUID groupId, boolean force) {
        ledger.run(sub, owner -> {
            ExpenseGroup group = groups.findByOwnerSubAndPublicId(sub, groupId).orElseThrow(Problems::groupNotFound);
            if (!force && memberNets.existsByOwnerSubAndGroupIdAndNetMinorNot(sub, group.getId(), 0L)) {
                throw Problems.groupNotSettled();
            }
            groups.delete(group);
        });
    }

    /** Adds a person to the group; adding a member again changes nothing. */
    public GroupDetailDto addMember(UUID sub, UUID groupId, UUID personId) {
        return ledger.write(sub, owner -> {
            ExpenseGroup group = groups.findByOwnerSubAndPublicId(sub, groupId).orElseThrow(Problems::groupNotFound);
            Person person = people.findByOwnerSubAndPublicId(sub, personId).orElseThrow(Problems::personNotFound);
            List<MemberRow> current = members.findMembers(sub, group.getId());
            if (current.stream().anyMatch(member -> member.personId() == person.getId())) {
                return detail(group, current);
            }
            if (current.size() >= limits.membersPerGroup()) {
                throw Problems.membersLimit(limits.membersPerGroup());
            }
            members.save(new GroupMember(sub, group.getId(), person.getId()));
            List<MemberRow> all = new ArrayList<>(current);
            all.add(new MemberRow(person.getId(), person.getPublicId(), person.getName(), person.isSelf(), 0));
            all.sort(Comparator.comparingLong(MemberRow::personId));
            return detail(group, all);
        });
    }

    /** Removes a person from the group, unless they have expenses or payments in it. */
    public void removeMember(UUID sub, UUID groupId, UUID personId) {
        ledger.run(sub, owner -> {
            ExpenseGroup group = groups.findByOwnerSubAndPublicId(sub, groupId).orElseThrow(Problems::groupNotFound);
            Person person = people.findByOwnerSubAndPublicId(sub, personId).orElseThrow(Problems::personNotFound);
            if (hasActivity(sub, group.getId(), person.getId())) {
                throw Problems.memberHasActivity();
            }
            if (members.deleteByOwnerSubAndGroupIdAndPersonId(sub, group.getId(), person.getId()) == 0) {
                throw Problems.notAMember();
            }
        });
    }

    private boolean hasExpensesOrSettlements(UUID sub, long groupId) {
        return expenses.existsByOwnerSubAndGroupId(sub, groupId) || settlements.existsByOwnerSubAndGroupId(sub, groupId);
    }

    /** True when the person paid or shares an expense of the group, or sent or received a payment in it. */
    private boolean hasActivity(UUID sub, long groupId, long personId) {
        return expenses.existsByOwnerSubAndGroupIdAndPaidBy(sub, groupId, personId)
                || splits.existsByOwnerSubAndGroupIdAndPersonId(sub, groupId, personId)
                || settlements.existsInvolving(sub, groupId, personId);
    }

    static GroupSummaryDto summary(GroupRow row) {
        return new GroupSummaryDto(row.publicId(), row.name(), row.currency(), (int) row.memberCount(), row.myBalanceMinor());
    }

    private static GroupDetailDto detail(ExpenseGroup group, List<MemberRow> members) {
        return detail(group.getPublicId(), group.getName(), group.getCurrency(), group.getVersion(), members);
    }

    /** The owner's own balance is the net of the own person among the members, 0 when it is not one of them. */
    private static GroupDetailDto detail(UUID id, String name, String currency, long version, List<MemberRow> members) {
        long mine = members.stream().filter(MemberRow::self).mapToLong(MemberRow::netMinor).findFirst().orElse(0);
        List<MemberDto> shown = members.stream().map(member -> new MemberDto(member.publicId(), member.name())).toList();
        return new GroupDetailDto(id, name, currency, members.size(), mine, version, shown);
    }
}

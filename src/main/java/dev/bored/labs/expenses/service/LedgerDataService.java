package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.Expense;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.ExpenseSplit;
import dev.bored.labs.expenses.domain.GroupMember;
import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.expenses.domain.Settlement;
import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.logic.Currencies;
import dev.bored.labs.expenses.logic.Dates;
import dev.bored.labs.expenses.logic.EmailMask;
import dev.bored.labs.expenses.repo.ExpenseRepository;
import dev.bored.labs.expenses.repo.ExpenseSplitRepository;
import dev.bored.labs.expenses.repo.GroupMemberRepository;
import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository;
import dev.bored.labs.expenses.repo.LedgerOwnerRepository.Holdings;
import dev.bored.labs.expenses.repo.PersonRepository;
import dev.bored.labs.expenses.repo.SettlementRepository;
import dev.bored.labs.expenses.service.ExpenseRules.Checked;
import dev.bored.labs.expenses.service.ExpenseRules.Share;
import dev.bored.labs.expenses.web.DataDtos;
import dev.bored.labs.expenses.web.DataDtos.ImportResult;
import dev.bored.labs.expenses.web.DataDtos.LedgerExport;
import dev.bored.labs.expenses.web.DataDtos.LedgerGroup;
import dev.bored.labs.expenses.web.DataDtos.LedgerPerson;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.SplitRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Export, import and delete-all: everything an account owns as one document, and back. Everything runs under the
 * account's ledger lock, so an export is one consistent state and an import is all or nothing. Names, emails,
 * descriptions and amounts are never logged.
 */
@Service
@RequiredArgsConstructor
public class LedgerDataService {

    /** A group of a document whose expenses and payments have been checked against the rules of the single operations. */
    private record ImportedGroup(LedgerGroup source, List<Checked> expenses, List<Payment> payments) {
    }

    private record Payment(UUID from, UUID to, long amountMinor, LocalDate date) {
    }

    /** An expense that is going to be saved, with the participants that go with it. */
    private record Pending(Expense expense, List<Share> shares) {
    }

    private final LedgerOwners ledger;
    private final LedgerOwnerRepository owners;
    private final PersonRepository people;
    private final GroupRepository groups;
    private final GroupMemberRepository members;
    private final ExpenseRepository expenses;
    private final ExpenseSplitRepository splits;
    private final SettlementRepository settlements;
    private final Limits limits;

    /**
     * Everything the account owns. People carry the masked email only. Expenses and payments come oldest first, so that
     * importing the document again keeps their order.
     */
    public LedgerExport export(UUID sub) {
        return ledger.write(sub, owner -> {
            Map<Long, List<UUID>> membersOf = new HashMap<>();
            members.findAllLinks(sub).forEach(link ->
                    membersOf.computeIfAbsent(link.groupId(), group -> new ArrayList<>()).add(link.personId()));
            Map<Long, List<SplitRequest>> splitsOf = new HashMap<>();
            splits.findAllRows(sub).forEach(row -> splitsOf.computeIfAbsent(row.expenseId(), expense -> new ArrayList<>())
                    .add(new SplitRequest(row.personId(), row.value())));
            Map<Long, List<ExpenseRequest>> expensesOf = new HashMap<>();
            expenses.findAllForExport(sub).forEach(row -> expensesOf.computeIfAbsent(row.groupId(), group -> new ArrayList<>())
                    .add(new ExpenseRequest(row.description(), row.amountMinor(), row.paidBy(), row.splitType(),
                            row.date().toString(), splitsOf.getOrDefault(row.id(), List.of()))));
            Map<Long, List<SettlementRequest>> paymentsOf = new HashMap<>();
            settlements.findAllForExport(sub).forEach(row -> paymentsOf.computeIfAbsent(row.groupId(), group -> new ArrayList<>())
                    .add(new SettlementRequest(row.from(), row.to(), row.amountMinor(), row.date().toString())));

            List<LedgerGroup> exportedGroups = groups.findAllByOwnerSubOrderByIdAsc(sub).stream()
                    .map(group -> new LedgerGroup(group.getName(), group.getCurrency(),
                            membersOf.getOrDefault(group.getId(), List.of()), expensesOf.getOrDefault(group.getId(), List.of()),
                            paymentsOf.getOrDefault(group.getId(), List.of())))
                    .toList();
            List<LedgerPerson> exportedPeople = people.findAllByOwnerSubOrderByIdAsc(sub).stream()
                    .map(person -> new LedgerPerson(person.getPublicId(), person.getName(), person.isSelf(),
                            EmailMask.mask(person.getEmail()), null))
                    .toList();
            return new LedgerExport(DataDtos.FORMAT, DataDtos.FORMAT_VERSION, Instant.now().truncatedTo(ChronoUnit.SECONDS),
                    exportedPeople, exportedGroups);
        });
    }

    /**
     * Adds the people, groups, expenses and payments of a document to the account; nothing that exists is changed. The
     * document is checked with the rules of the single operations before the database is touched: a document that
     * breaks a rule or a limit by itself is a 400. What the account holds is read under the lock: a document that would
     * take the account past a limit is a 409. The person marked as the owner stands for the owner's own record.
     */
    public ImportResult importLedger(UUID sub, LedgerExport document) {
        if (!DataDtos.FORMAT.equals(document.format()) || document.formatVersion() != DataDtos.FORMAT_VERSION) {
            throw Problems.notALedgerExport();
        }
        requireWithinLimits(document);
        Set<UUID> everyone = personIds(document.people());
        List<ImportedGroup> checked = document.groups().stream().map(group -> check(group, everyone)).toList();
        return ledger.write(sub, owner -> add(sub, document.people(), checked));
    }

    /** Deletes the account itself; the database removes everything it owns. The next call starts a fresh ledger. */
    public void deleteAll(UUID sub) {
        ledger.run(sub, owners::delete);
    }

    private void requireWithinLimits(LedgerExport document) {
        int expenseCount = 0;
        int paymentCount = 0;
        boolean over = document.people().size() > limits.people() || document.groups().size() > limits.groups();
        for (LedgerGroup group : document.groups()) {
            expenseCount += group.expenses().size();
            paymentCount += group.settlements().size();
            over |= group.memberIds().size() > limits.membersPerGroup() || group.expenses().size() > limits.expensesPerGroup();
        }
        if (over || expenseCount > limits.expensesPerOwner() || paymentCount > limits.settlementsPerOwner()) {
            throw Problems.importOverLimits();
        }
    }

    /** The ids of the people: each used once, and at most one person marked as the owner. */
    private static Set<UUID> personIds(List<LedgerPerson> people) {
        Set<UUID> ids = new HashSet<>();
        int owners = 0;
        for (LedgerPerson person : people) {
            if (!ids.add(person.id())) {
                throw Problems.importIdTwice();
            }
            if (person.isSelf()) {
                owners++;
            }
        }
        if (owners > 1) {
            throw Problems.importSelfTwice();
        }
        return ids;
    }

    private static ImportedGroup check(LedgerGroup group, Set<UUID> everyone) {
        Currencies.require(group.currency());
        Set<UUID> inGroup = new HashSet<>(group.memberIds());
        if (!everyone.containsAll(inGroup)) {
            throw Problems.memberNotAPerson();
        }
        List<Checked> expenses = group.expenses().stream().map(expense -> ExpenseRules.check(expense, inGroup)).toList();
        List<Payment> payments = group.settlements().stream().map(payment -> payment(payment, inGroup)).toList();
        return new ImportedGroup(group, expenses, payments);
    }

    private static Payment payment(SettlementRequest request, Set<UUID> inGroup) {
        LocalDate date = Dates.parse(request.date());
        if (request.fromPersonId().equals(request.toPersonId())) {
            throw Problems.paymentToSelf();
        }
        if (!inGroup.contains(request.fromPersonId()) || !inGroup.contains(request.toPersonId())) {
            throw Problems.personNotInGroup();
        }
        return new Payment(request.fromPersonId(), request.toPersonId(), request.amountMinor(), date);
    }

    private ImportResult add(UUID sub, List<LedgerPerson> documentPeople, List<ImportedGroup> imported) {
        List<LedgerPerson> newcomers = documentPeople.stream().filter(person -> !person.isSelf()).toList();
        int expenseCount = imported.stream().mapToInt(group -> group.expenses().size()).sum();
        int paymentCount = imported.stream().mapToInt(group -> group.payments().size()).sum();
        Holdings held = owners.findHoldings(sub);
        requireRoom(held, newcomers.size(), imported.size(), expenseCount, paymentCount);

        Map<UUID, Long> internal = new HashMap<>();
        documentPeople.stream().filter(LedgerPerson::isSelf).forEach(self -> internal.put(self.id(), held.selfId()));
        List<Person> created = newcomers.stream().map(person -> Person.of(sub, person.name(), person.email())).toList();
        people.saveAll(created);
        for (int i = 0; i < created.size(); i++) {
            internal.put(newcomers.get(i).id(), created.get(i).getId());
        }
        List<ExpenseGroup> newGroups = imported.stream()
                .map(group -> new ExpenseGroup(sub, group.source().name(), group.source().currency())).toList();
        groups.saveAll(newGroups);
        for (int i = 0; i < imported.size(); i++) {
            addGroup(sub, newGroups.get(i).getId(), imported.get(i), internal);
        }
        return new ImportResult(created.size(), imported.size(), expenseCount, paymentCount);
    }

    private void requireRoom(Holdings held, int newPeople, int newGroups, int newExpenses, int newPayments) {
        if (held.people() + newPeople > limits.people()) {
            throw Problems.importPastLimit(limits.people(), "people");
        }
        if (held.groups() + newGroups > limits.groups()) {
            throw Problems.importPastLimit(limits.groups(), "groups");
        }
        if (held.expenses() + newExpenses > limits.expensesPerOwner()) {
            throw Problems.importPastLimit(limits.expensesPerOwner(), "expenses");
        }
        if (held.settlements() + newPayments > limits.settlementsPerOwner()) {
            throw Problems.importPastLimit(limits.settlementsPerOwner(), "settlements");
        }
    }

    /** Members, expenses with their participants, and payments of one group, each saved in one batch. */
    private void addGroup(UUID sub, long groupId, ImportedGroup imported, Map<UUID, Long> internal) {
        members.saveAll(imported.source().memberIds().stream()
                .map(member -> new GroupMember(sub, groupId, internal.get(member))).toList());
        List<Pending> pending = imported.expenses().stream()
                .map(checked -> new Pending(new Expense(sub, groupId, checked.description(), checked.amountMinor(),
                        internal.get(checked.paidBy()), checked.splitType(), checked.date()), checked.shares()))
                .toList();
        expenses.saveAll(pending.stream().map(Pending::expense).toList());
        List<ExpenseSplit> participants = new ArrayList<>();
        for (Pending expense : pending) {
            for (int position = 0; position < expense.shares().size(); position++) {
                Share share = expense.shares().get(position);
                participants.add(new ExpenseSplit(sub, groupId, expense.expense().getId(), internal.get(share.person()),
                        share.owedMinor(), share.value(), position));
            }
        }
        splits.saveAll(participants);
        settlements.saveAll(imported.payments().stream()
                .map(payment -> new Settlement(sub, groupId, internal.get(payment.from()), internal.get(payment.to()),
                        payment.amountMinor(), payment.date()))
                .toList());
    }
}

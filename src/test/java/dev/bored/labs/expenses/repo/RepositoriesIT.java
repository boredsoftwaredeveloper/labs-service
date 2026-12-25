package dev.bored.labs.expenses.repo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import dev.bored.labs.expenses.domain.Expense;
import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.ExpenseSplit;
import dev.bored.labs.expenses.domain.ExpenseSplitId;
import dev.bored.labs.expenses.domain.GroupMember;
import dev.bored.labs.expenses.domain.LedgerOwner;
import dev.bored.labs.expenses.domain.MemberNet;
import dev.bored.labs.expenses.domain.MemberNetId;
import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.expenses.domain.Settlement;
import dev.bored.labs.expenses.domain.SplitType;
import dev.bored.labs.support.AbstractIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

/** The entity mappings and the owner-scoped query methods, against the real schema. */
class RepositoriesIT extends AbstractIntegrationTest {

    @Autowired
    private LedgerOwnerRepository owners;

    @Autowired
    private PersonRepository people;

    @Autowired
    private GroupRepository groups;

    @Autowired
    private GroupMemberRepository members;

    @Autowired
    private ExpenseRepository expenses;

    @Autowired
    private ExpenseSplitRepository splits;

    @Autowired
    private SettlementRepository settlements;

    @Autowired
    private MemberNetRepository memberNets;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private TransactionTemplate transactions;

    private LedgerOwner lockedOwner(UUID sub) {
        return transactions.execute(status -> owners.findWithLockByOwnerSub(sub)).orElseThrow();
    }

    @Test
    void anOwnerIsNewUntilSavedAndNotNewWhenLoaded() {
        UUID sub = UUID.randomUUID();
        LedgerOwner owner = new LedgerOwner(sub);
        assertThat(owner.isNew()).isTrue();

        owners.saveAndFlush(owner);

        assertThat(owner.isNew()).isFalse();
        assertThat(lockedOwner(sub).isNew()).isFalse();
        assertThat(lockedOwner(sub).getId()).isEqualTo(sub);
    }

    @Test
    void theLockQueryFindsOnlyTheOwnersOwnRowAndTheDefaultCurrencyIsStored() {
        UUID sub = fx.owner();

        transactions.executeWithoutResult(status ->
                owners.findWithLockByOwnerSub(sub).orElseThrow().setDefaultCurrency("INR"));
        Optional<LedgerOwner> someoneElse = transactions.execute(status -> owners.findWithLockByOwnerSub(UUID.randomUUID()));

        assertThat(lockedOwner(sub).getDefaultCurrency()).isEqualTo("INR");
        assertThat(someoneElse).isEmpty();
    }

    @Test
    void aPersonIsStrippedAndItsEmailLowerCased() {
        UUID sub = fx.owner();

        Person saved = people.save(Person.of(sub, "  Ben ", " BEN@Example.com "));
        Person loaded = people.findByOwnerSubAndPublicId(sub, saved.getPublicId()).orElseThrow();

        assertThat(loaded.getName()).isEqualTo("Ben");
        assertThat(loaded.getEmail()).isEqualTo("ben@example.com");
        assertThat(loaded.isSelf()).isFalse();
    }

    @Test
    void aPersonCanBeRenamedAndItsEmailChangedOrRemoved() {
        UUID sub = fx.owner();
        UUID id = people.save(Person.of(sub, "Ben", null)).getPublicId();

        transactions.executeWithoutResult(status -> {
            Person person = people.findByOwnerSubAndPublicId(sub, id).orElseThrow();
            person.rename(" Ben K ");
            person.changeEmail("New@Example.com");
        });
        Person changed = people.findByOwnerSubAndPublicId(sub, id).orElseThrow();
        assertThat(changed.getName()).isEqualTo("Ben K");
        assertThat(changed.getEmail()).isEqualTo("new@example.com");

        transactions.executeWithoutResult(status ->
                people.findByOwnerSubAndPublicId(sub, id).orElseThrow().changeEmail(null));
        assertThat(people.findByOwnerSubAndPublicId(sub, id).orElseThrow().getEmail()).isNull();
    }

    @Test
    void peopleAreFoundAndCountedOnlyThroughTheirOwner() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        Person asha = people.save(Person.of(a, "Asha", null));
        people.save(Person.self(a));

        assertThat(people.findByOwnerSubAndPublicId(b, asha.getPublicId())).isEmpty();
        assertThat(people.findAllByOwnerSubAndPublicIdIn(b, List.of(asha.getPublicId()))).isEmpty();
        assertThat(people.findAllByOwnerSubAndPublicIdIn(a, List.of(asha.getPublicId()))).hasSize(1);
        assertThat(people.countByOwnerSub(a)).isEqualTo(2);
        assertThat(people.countByOwnerSub(b)).isZero();
        assertThat(people.findByOwnerSubAndSelfTrue(a)).get().extracting(Person::getName).isEqualTo("You");
        assertThat(people.findByOwnerSubAndSelfTrue(b)).isEmpty();
    }

    @Test
    void anOwnerCannotGetASecondOwnPerson() {
        UUID sub = fx.owner();
        people.save(Person.self(sub));

        assertThatThrownBy(() -> people.save(Person.self(sub))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aPersonIsDeletedByItsOwner() {
        UUID sub = fx.owner();
        Person ben = people.save(Person.of(sub, "Ben", null));

        transactions.executeWithoutResult(status ->
                people.delete(people.findByOwnerSubAndPublicId(sub, ben.getPublicId()).orElseThrow()));

        assertThat(people.countByOwnerSub(sub)).isZero();
    }

    @Test
    void aGroupVersionStartsAtZeroAndRisesOnlyWhenTheGroupChanges() {
        UUID a = fx.owner();
        ExpenseGroup created = groups.save(new ExpenseGroup(a, " Goa trip ", "INR"));
        assertThat(created.getVersion()).isZero();

        ExpenseGroup unchanged = transactions.execute(status -> {
            ExpenseGroup group = groups.findByOwnerSubAndPublicId(a, created.getPublicId()).orElseThrow();
            group.update("Goa trip", "INR");
            return groups.saveAndFlush(group);
        });
        ExpenseGroup renamed = transactions.execute(status -> {
            ExpenseGroup group = groups.findByOwnerSubAndPublicId(a, created.getPublicId()).orElseThrow();
            group.update("Goa trip 2026", "INR");
            return groups.saveAndFlush(group);
        });

        assertThat(unchanged.getVersion()).isZero();
        assertThat(renamed.getVersion()).isEqualTo(1);
        assertThat(renamed.getName()).isEqualTo("Goa trip 2026");
        assertThat(renamed.getCurrency()).isEqualTo("INR");
        assertThat(groups.countByOwnerSub(a)).isEqualTo(1);
        assertThat(groups.findByOwnerSubAndPublicId(fx.owner(), created.getPublicId())).isEmpty();
    }

    @Test
    void aGroupIsDeletedByItsOwner() {
        UUID sub = fx.owner();
        ExpenseGroup group = groups.save(new ExpenseGroup(sub, "Goa trip", "INR"));

        transactions.executeWithoutResult(status ->
                groups.delete(groups.findByOwnerSubAndPublicId(sub, group.getPublicId()).orElseThrow()));

        assertThat(groups.countByOwnerSub(sub)).isZero();
    }

    @Test
    void membersAreSavedCheckedAndRemovedOnlyThroughTheirOwner() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        Person asha = people.save(Person.of(a, "Asha", null));
        Person ben = people.save(Person.of(a, "Ben", null));
        ExpenseGroup group = groups.save(new ExpenseGroup(a, "Goa trip", "INR"));
        members.saveAll(List.of(
                new GroupMember(a, group.getId(), asha.getId()), new GroupMember(a, group.getId(), ben.getId())));

        assertThat(members.existsByOwnerSubAndPersonId(a, asha.getId())).isTrue();
        assertThat(members.existsByOwnerSubAndPersonId(b, asha.getId())).isFalse();
        assertThat(members.deleteByOwnerSubAndGroupIdAndPersonId(b, group.getId(), asha.getId())).isZero();
        assertThat(members.deleteByOwnerSubAndGroupIdAndPersonId(a, group.getId(), asha.getId())).isEqualTo(1);
        assertThat(members.deleteByOwnerSubAndGroupIdAndPersonId(a, group.getId(), asha.getId())).isZero();
        assertThat(members.existsByOwnerSubAndPersonId(a, asha.getId())).isFalse();
        assertThat(members.existsByOwnerSubAndPersonId(a, ben.getId())).isTrue();
    }

    @Test
    void aMemberIsNewUntilSavedAndItsIdIsTheGroupAndPerson() {
        UUID a = fx.owner();
        Person asha = people.save(Person.of(a, "Asha", null));
        ExpenseGroup group = groups.save(new ExpenseGroup(a, "Goa trip", "INR"));
        GroupMember member = new GroupMember(a, group.getId(), asha.getId());
        assertThat(member.isNew()).isTrue();

        members.save(member);

        assertThat(member.isNew()).isFalse();
        assertThat(member.getId().groupId()).isEqualTo(group.getId());
        assertThat(member.getId().personId()).isEqualTo(asha.getId());
    }

    @Test
    void rowsSavedInOneTransactionGetDistinctAscendingIdsFromTheSequenceAcrossSeveralBlocksOfFifty() {
        UUID sub = fx.owner();
        List<Long> ids = new ArrayList<>();

        transactions.executeWithoutResult(status -> {
            for (int i = 0; i < 120; i++) {
                ids.add(people.save(Person.of(sub, "Person " + i, null)).getId());
            }
        });

        assertThat(ids).doesNotHaveDuplicates().isSorted();
        assertThat(people.countByOwnerSub(sub)).isEqualTo(120);
    }

    /** A group of one account with two members. */
    private record Goa(UUID sub, long group, long other, long asha, long ben) {
    }

    private Goa goa() {
        UUID sub = fx.owner();
        long asha = fx.person(sub, "Asha");
        long ben = fx.person(sub, "Ben");
        long group = fx.group(sub, "Goa trip", "INR");
        long other = fx.group(sub, "Flat", "INR");
        fx.member(sub, group, asha);
        fx.member(sub, group, ben);
        return new Goa(sub, group, other, asha, ben);
    }

    private Expense dinner(Goa goa) {
        return expenses.save(new Expense(goa.sub(), goa.group(), "  Dinner at the beach shack ", 10_001, goa.asha(),
                SplitType.EQUAL, LocalDate.of(2026, 12, 22)));
    }

    @Test
    void anExpenseIsStrippedStartsAtVersionZeroAndIsFoundOnlyThroughItsOwnerAndItsGroup() {
        Goa goa = goa();

        Expense saved = dinner(goa);
        Expense found = expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId()).orElseThrow();

        assertThat(found.getId()).isNotNull().isEqualTo(saved.getId());
        assertThat(found.getGroupId()).isEqualTo(goa.group());
        assertThat(found.getDescription()).isEqualTo("Dinner at the beach shack");
        assertThat(found.getAmountMinor()).isEqualTo(10_001);
        assertThat(found.getPaidBy()).isEqualTo(goa.asha());
        assertThat(found.getSplitType()).isEqualTo(SplitType.EQUAL);
        assertThat(found.getExpenseDate()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(found.getVersion()).isZero();
        assertThat(expenses.findByOwnerSubAndGroupIdAndPublicId(fx.owner(), goa.group(), saved.getPublicId())).isEmpty();
        assertThat(expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.other(), saved.getPublicId())).isEmpty();
    }

    @Test
    void everyEditOfAnExpenseCountsTheVersionUpEvenAnIdenticalOne() {
        Goa goa = goa();
        Expense saved = dinner(goa);

        transactions.executeWithoutResult(status -> expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId())
                .orElseThrow().replace("Dinner at the beach shack", 10_001, goa.asha(), SplitType.EQUAL, LocalDate.of(2026, 12, 22)));
        assertThat(expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId()).orElseThrow().getVersion())
                .isEqualTo(1);

        transactions.executeWithoutResult(status -> expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId())
                .orElseThrow().replace(" Taxi ", 12_000, goa.ben(), SplitType.EXACT, LocalDate.of(2026, 12, 23)));
        Expense edited = expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId()).orElseThrow();

        assertThat(edited.getVersion()).isEqualTo(2);
        assertThat(edited.getDescription()).isEqualTo("Taxi");
        assertThat(edited.getAmountMinor()).isEqualTo(12_000);
        assertThat(edited.getPaidBy()).isEqualTo(goa.ben());
        assertThat(edited.getSplitType()).isEqualTo(SplitType.EXACT);
        assertThat(edited.getExpenseDate()).isEqualTo(LocalDate.of(2026, 12, 23));
    }

    @Test
    void splitsAreNewUntilSavedKeepTheirValueAndPositionAndAreFoundOnlyThroughTheirOwner() {
        Goa goa = goa();
        Expense expense = dinner(goa);
        ExpenseSplit first = new ExpenseSplit(goa.sub(), goa.group(), expense.getId(), goa.ben(), 5_000, 3_000L, 0);
        ExpenseSplit second = new ExpenseSplit(goa.sub(), goa.group(), expense.getId(), goa.asha(), 5_001, null, 1);
        assertThat(first.isNew()).isTrue();

        splits.saveAll(List.of(first, second));

        assertThat(first.isNew()).isFalse();
        assertThat(first.getId()).isEqualTo(new ExpenseSplitId(expense.getId(), goa.ben()));
        List<ExpenseSplit> found = splits.findAllByOwnerSubAndExpenseId(goa.sub(), expense.getId());
        assertThat(found).extracting(ExpenseSplit::getPersonId).containsExactlyInAnyOrder(goa.ben(), goa.asha());
        ExpenseSplit ben = found.stream().filter(split -> split.getPersonId() == goa.ben()).findFirst().orElseThrow();
        ExpenseSplit asha = found.stream().filter(split -> split.getPersonId() == goa.asha()).findFirst().orElseThrow();
        assertThat(ben.isNew()).isFalse();
        assertThat(ben.getOwedMinor()).isEqualTo(5_000);
        assertThat(ben.getSplitValue()).isEqualTo(3_000L);
        assertThat(ben.getPosition()).isZero();
        assertThat(asha.getSplitValue()).isNull();
        assertThat(asha.getPosition()).isEqualTo(1);
        assertThat(splits.findAllByOwnerSubAndExpenseId(fx.owner(), expense.getId())).isEmpty();
    }

    @Test
    void aSplitCanBeChangedAndDeletedAndAnExpenseTakesItsSplitsWithIt() {
        Goa goa = goa();
        Expense expense = dinner(goa);
        splits.saveAll(List.of(
                new ExpenseSplit(goa.sub(), goa.group(), expense.getId(), goa.asha(), 5_001, null, 0),
                new ExpenseSplit(goa.sub(), goa.group(), expense.getId(), goa.ben(), 5_000, null, 1)));

        transactions.executeWithoutResult(status -> splits.findAllByOwnerSubAndExpenseId(goa.sub(), expense.getId()).stream()
                .filter(split -> split.getPersonId() == goa.asha()).findFirst().orElseThrow().change(7_000, 7_000L, 1));
        ExpenseSplit changed = splits.findAllByOwnerSubAndExpenseId(goa.sub(), expense.getId()).stream()
                .filter(split -> split.getPersonId() == goa.asha()).findFirst().orElseThrow();
        assertThat(changed.getOwedMinor()).isEqualTo(7_000);
        assertThat(changed.getSplitValue()).isEqualTo(7_000L);
        assertThat(changed.getPosition()).isEqualTo(1);

        transactions.executeWithoutResult(status -> splits.delete(splits.findAllByOwnerSubAndExpenseId(goa.sub(), expense.getId())
                .stream().filter(split -> split.getPersonId() == goa.ben()).findFirst().orElseThrow()));
        assertThat(splits.findAllByOwnerSubAndExpenseId(goa.sub(), expense.getId())).hasSize(1);

        transactions.executeWithoutResult(status -> expenses.delete(
                expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), expense.getPublicId()).orElseThrow()));
        assertThat(splits.findAllByOwnerSubAndExpenseId(goa.sub(), expense.getId())).isEmpty();
        assertThat(expenses.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), expense.getPublicId())).isEmpty();
    }

    @Test
    void aBalanceReadInTheTransactionThatSavedAnExpenseSeesItBeforeItIsFlushed() {
        Goa goa = goa();

        List<GroupMemberRepository.MemberRow> rows = transactions.execute(status -> {
            Expense expense = expenses.save(new Expense(goa.sub(), goa.group(), "Dinner", 10_001, goa.asha(),
                    SplitType.EQUAL, LocalDate.of(2026, 12, 22)));
            splits.saveAll(List.of(
                    new ExpenseSplit(goa.sub(), goa.group(), expense.getId(), goa.asha(), 5_001, null, 0),
                    new ExpenseSplit(goa.sub(), goa.group(), expense.getId(), goa.ben(), 5_000, null, 1)));
            return members.findMembers(goa.sub(), goa.group());
        });

        assertThat(rows).extracting(GroupMemberRepository.MemberRow::personId, GroupMemberRepository.MemberRow::netMinor)
                .containsExactly(tuple(goa.asha(), 5_000L), tuple(goa.ben(), -5_000L));
    }

    @Test
    void theViewIsMappedAsAnEntityKeyedByGroupAndPerson() {
        Goa goa = goa();
        long dinner = fx.expense(goa.sub(), goa.group(), goa.asha(), 10_001);
        fx.split(goa.sub(), goa.group(), dinner, goa.asha(), 5_001);
        fx.split(goa.sub(), goa.group(), dinner, goa.ben(), 5_000);

        assertThat(entityManager.find(MemberNet.class, new MemberNetId(goa.group(), goa.asha())).getNetMinor()).isEqualTo(5_000);
        assertThat(entityManager.find(MemberNet.class, new MemberNetId(goa.group(), goa.ben())).getNetMinor()).isEqualTo(-5_000);
    }

    @Test
    void aGroupIsSettledUpWhenNoMemberIsOwedOrOwesAnything() {
        Goa goa = goa();
        assertThat(memberNets.existsByOwnerSubAndGroupIdAndNetMinorNot(goa.sub(), goa.group(), 0L)).isFalse();

        long expense = fx.expense(goa.sub(), goa.group(), goa.asha(), 100);
        fx.split(goa.sub(), goa.group(), expense, goa.ben(), 100);
        assertThat(memberNets.existsByOwnerSubAndGroupIdAndNetMinorNot(goa.sub(), goa.group(), 0L)).isTrue();
        assertThat(memberNets.existsByOwnerSubAndGroupIdAndNetMinorNot(fx.owner(), goa.group(), 0L)).isFalse();

        fx.settlement(goa.sub(), goa.group(), goa.ben(), goa.asha(), 100);
        assertThat(memberNets.existsByOwnerSubAndGroupIdAndNetMinorNot(goa.sub(), goa.group(), 0L)).isFalse();
    }

    @Test
    void aSettlementIsFoundOnlyThroughItsOwnerAndItsGroupAndCanBeDeleted() {
        Goa goa = goa();

        Settlement saved = settlements.save(new Settlement(goa.sub(), goa.group(), goa.ben(), goa.asha(), 4_381,
                LocalDate.of(2026, 12, 25)));
        Settlement found = settlements.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId()).orElseThrow();

        assertThat(found.getId()).isNotNull().isEqualTo(saved.getId());
        assertThat(found.getGroupId()).isEqualTo(goa.group());
        assertThat(found.getFromPerson()).isEqualTo(goa.ben());
        assertThat(found.getToPerson()).isEqualTo(goa.asha());
        assertThat(found.getAmountMinor()).isEqualTo(4_381);
        assertThat(found.getSettledOn()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(settlements.findByOwnerSubAndGroupIdAndPublicId(fx.owner(), goa.group(), saved.getPublicId())).isEmpty();
        assertThat(settlements.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.other(), saved.getPublicId())).isEmpty();

        transactions.executeWithoutResult(status -> settlements.delete(
                settlements.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId()).orElseThrow()));
        assertThat(settlements.findByOwnerSubAndGroupIdAndPublicId(goa.sub(), goa.group(), saved.getPublicId())).isEmpty();
    }
}

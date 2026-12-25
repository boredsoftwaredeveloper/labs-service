package dev.bored.labs.expenses.repo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.labs.expenses.domain.ExpenseGroup;
import dev.bored.labs.expenses.domain.GroupMember;
import dev.bored.labs.expenses.domain.LedgerOwner;
import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.support.AbstractIntegrationTest;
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
}

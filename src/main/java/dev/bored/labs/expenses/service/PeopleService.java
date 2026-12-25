package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.domain.Person;
import dev.bored.labs.expenses.limits.Limits;
import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.expenses.logic.EmailMask;
import dev.bored.labs.expenses.query.BalanceQueries;
import dev.bored.labs.expenses.query.BalanceQueries.BalanceRow;
import dev.bored.labs.expenses.query.PeopleQueries;
import dev.bored.labs.expenses.query.PeopleQueries.PersonRow;
import dev.bored.labs.expenses.repo.GroupMemberRepository;
import dev.bored.labs.expenses.repo.PersonRepository;
import dev.bored.labs.expenses.web.Dtos.CurrencyNet;
import dev.bored.labs.expenses.web.Dtos.PeopleBalancesDto;
import dev.bored.labs.expenses.web.Dtos.PersonBalance;
import dev.bored.labs.expenses.web.Dtos.PersonDto;
import dev.bored.labs.expenses.web.Dtos.PersonPage;
import dev.bored.labs.expenses.web.PersonInput;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The owner's own address book. A person is only ever found through the owner, so another account's id is answered
 * like an unknown one. Names and emails are never logged.
 */
@Service
@RequiredArgsConstructor
public class PeopleService {

    private final LedgerOwners ledger;
    private final PeopleQueries queries;
    private final BalanceQueries balances;
    private final PersonRepository people;
    private final GroupMemberRepository members;
    private final Limits limits;

    /** A page of people, newest first, the owner's own record included. */
    public PersonPage list(UUID sub, String before, Integer limit) {
        long beforeId = Cursor.decode(before);
        int size = Cursor.pageSize(limit);
        List<PersonRow> rows = before == null
                ? ledger.read(sub, () -> Optional.of(queries.page(sub, beforeId, size + 1)).filter(found -> !found.isEmpty()))
                : queries.page(sub, beforeId, size + 1);
        Cursor.Page<PersonDto> page = Cursor.page(rows, size, PersonRow::id, PeopleService::dto);
        return new PersonPage(page.items(), page.nextBefore());
    }

    /** Every person's net balance per currency, summed over the groups the person is in; none when in no group. */
    public PeopleBalancesDto balances(UUID sub) {
        List<BalanceRow> rows = ledger.read(sub, () -> Optional.of(balances.people(sub)).filter(found -> !found.isEmpty()));
        Map<UUID, List<CurrencyNet>> byPerson = new LinkedHashMap<>();
        for (BalanceRow row : rows) {
            List<CurrencyNet> nets = byPerson.computeIfAbsent(row.personId(), id -> new ArrayList<>());
            if (row.currency() != null) {
                nets.add(new CurrencyNet(row.currency(), row.netMinor()));
            }
        }
        return new PeopleBalancesDto(byPerson.entrySet().stream()
                .map(entry -> new PersonBalance(entry.getKey(), entry.getValue())).toList());
    }

    public PersonDto create(UUID sub, PersonInput input) {
        return ledger.write(sub, owner -> {
            if (people.countByOwnerSub(sub) >= limits.people()) {
                throw Problems.peopleLimit(limits.people());
            }
            return dto(people.save(Person.of(sub, input.getName(), input.getEmail())));
        });
    }

    /** Replaces the name; the email is kept, removed or replaced as {@link PersonInput} says. */
    public PersonDto update(UUID sub, UUID personId, PersonInput input) {
        return ledger.write(sub, owner -> {
            Person person = people.findByOwnerSubAndPublicId(sub, personId).orElseThrow(Problems::personNotFound);
            if (person.isSelf()) {
                throw Problems.ownRecordCannotBeUpdated();
            }
            person.rename(input.getName());
            if (input.isEmailPresent()) {
                person.changeEmail(input.getEmail());
            }
            return dto(person);
        });
    }

    public void delete(UUID sub, UUID personId) {
        ledger.run(sub, owner -> {
            Person person = people.findByOwnerSubAndPublicId(sub, personId).orElseThrow(Problems::personNotFound);
            if (person.isSelf()) {
                throw Problems.ownRecordCannotBeDeleted();
            }
            if (members.existsByOwnerSubAndPersonId(sub, person.getId())) {
                throw Problems.personInGroup();
            }
            people.delete(person);
        });
    }

    private static PersonDto dto(PersonRow row) {
        return new PersonDto(row.publicId(), row.name(), EmailMask.mask(row.email()), row.self());
    }

    private static PersonDto dto(Person person) {
        return new PersonDto(person.getPublicId(), person.getName(), EmailMask.mask(person.getEmail()), person.isSelf());
    }
}

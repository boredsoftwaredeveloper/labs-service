package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Person;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface PersonRepository extends Repository<Person, Long> {

    /**
     * One person's balance in one currency, summed over the groups of that currency the person is in.
     *
     * @param currency null for a person who is in no group
     */
    record BalanceRow(UUID personId, String currency, long netMinor) {
    }

    Optional<Person> findByOwnerSubAndPublicId(UUID ownerSub, UUID publicId);

    Optional<Person> findByOwnerSubAndSelfTrue(UUID ownerSub);

    List<Person> findAllByOwnerSubAndPublicIdIn(UUID ownerSub, Collection<UUID> publicIds);

    /** Up to {@code limit} people with an id below {@code before}, newest first. */
    List<Person> findByOwnerSubAndIdLessThanOrderByIdDesc(UUID ownerSub, Long before, Limit limit);

    /** Every person of the owner, oldest first. */
    List<Person> findAllByOwnerSubOrderByIdAsc(UUID ownerSub);

    /** Every person of the owner with a net balance per currency, oldest person first, zero balances included. */
    @Query("""
            select new dev.bored.labs.expenses.repo.PersonRepository$BalanceRow(p.publicId, g.currency, coalesce(sum(n.netMinor), 0L))
            from Person p
            left join GroupMember m on m.ownerSub = p.ownerSub and m.personId = p.id
            left join ExpenseGroup g on g.ownerSub = m.ownerSub and g.id = m.groupId
            left join MemberNet n on n.ownerSub = m.ownerSub and n.groupId = m.groupId and n.personId = m.personId
            where p.ownerSub = :ownerSub
            group by p.id, p.publicId, g.currency
            order by p.id, g.currency""")
    List<BalanceRow> findBalances(@Param("ownerSub") UUID ownerSub);

    long countByOwnerSub(UUID ownerSub);

    <S extends Person> S save(S person);

    /** The ids come from a sequence, so the rows are inserted in batches. */
    <S extends Person> Iterable<S> saveAll(Iterable<S> people);

    void delete(Person person);
}

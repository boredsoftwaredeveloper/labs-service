package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.Person;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface PersonRepository extends Repository<Person, Long> {

    Optional<Person> findByOwnerSubAndPublicId(UUID ownerSub, UUID publicId);

    Optional<Person> findByOwnerSubAndSelfTrue(UUID ownerSub);

    List<Person> findAllByOwnerSubAndPublicIdIn(UUID ownerSub, Collection<UUID> publicIds);

    long countByOwnerSub(UUID ownerSub);

    <S extends Person> S save(S person);

    void delete(Person person);
}

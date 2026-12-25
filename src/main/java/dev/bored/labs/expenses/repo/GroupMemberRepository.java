package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.GroupMember;
import dev.bored.labs.expenses.domain.GroupMemberId;
import java.util.UUID;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;

public interface GroupMemberRepository extends Repository<GroupMember, GroupMemberId> {

    boolean existsByOwnerSubAndPersonId(UUID ownerSub, Long personId);

    /** Returns how many rows were removed: zero means the person was not a member. */
    @Transactional
    long deleteByOwnerSubAndGroupIdAndPersonId(UUID ownerSub, Long groupId, Long personId);

    <S extends GroupMember> S save(S member);

    <S extends GroupMember> Iterable<S> saveAll(Iterable<S> members);
}

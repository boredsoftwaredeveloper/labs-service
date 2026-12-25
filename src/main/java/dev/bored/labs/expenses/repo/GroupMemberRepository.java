package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.GroupMember;
import dev.bored.labs.expenses.domain.GroupMemberId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface GroupMemberRepository extends Repository<GroupMember, GroupMemberId> {

    /**
     * A member of a group with a balance.
     *
     * @param personId the internal id of the person, used to order and to compare
     * @param netMinor positive when the person is owed, negative when the person owes; 0 with no activity
     */
    record MemberRow(long personId, UUID publicId, String name, boolean self, long netMinor) {
    }

    boolean existsByOwnerSubAndPersonId(UUID ownerSub, Long personId);

    /** The members of a group with their names and balances, oldest person first. */
    @Query("""
            select new dev.bored.labs.expenses.repo.GroupMemberRepository$MemberRow(p.id, p.publicId, p.name, p.self, coalesce(n.netMinor, 0L))
            from GroupMember m
            join Person p on p.ownerSub = m.ownerSub and p.id = m.personId
            left join MemberNet n on n.ownerSub = m.ownerSub and n.groupId = m.groupId and n.personId = m.personId
            where m.ownerSub = :ownerSub and m.groupId = :groupId
            order by p.id""")
    List<MemberRow> findMembers(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId);

    /** Returns how many rows were removed: zero means the person was not a member. */
    @Transactional
    long deleteByOwnerSubAndGroupIdAndPersonId(UUID ownerSub, Long groupId, Long personId);

    <S extends GroupMember> S save(S member);

    <S extends GroupMember> Iterable<S> saveAll(Iterable<S> members);
}

package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.MemberNet;
import dev.bored.labs.expenses.domain.MemberNetId;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface MemberNetRepository extends Repository<MemberNet, MemberNetId> {

    /** True when somebody in the group is owed or owes something: the group is not settled up. */
    boolean existsByOwnerSubAndGroupIdAndNetMinorNot(UUID ownerSub, Long groupId, long netMinor);
}

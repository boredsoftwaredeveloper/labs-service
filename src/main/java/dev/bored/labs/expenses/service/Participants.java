package dev.bored.labs.expenses.service;

import dev.bored.labs.expenses.repo.GroupRepository;
import dev.bored.labs.expenses.repo.GroupRepository.ContextRow;
import dev.bored.labs.expenses.repo.PersonRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * The group an expense or a payment is for and the people in it, read in one statement, and the check that everyone
 * named is one of them. Two ways to fail to be a member are told apart: an id that is unknown or belongs to another
 * account is a 404, like an id in a path, so ids cannot be probed; one of the caller's own people who is not in the group
 * is a 400. The people are looked up only on this error path.
 */
@Component
@RequiredArgsConstructor
class Participants {

    /**
     * A group of the account and its members.
     *
     * @param groupId the internal id of the group
     * @param members the members of the group, from their public id to their internal id, oldest person first
     */
    record Context(long groupId, Map<UUID, Long> members) {
    }

    private final GroupRepository groups;
    private final PersonRepository people;

    /** The group and its members; a 404 when there is no such group or it is not the caller's. */
    Context context(UUID sub, UUID groupId) {
        List<ContextRow> rows = groups.findContext(sub, groupId);
        if (rows.isEmpty()) {
            throw Problems.groupNotFound();
        }
        Map<UUID, Long> members = new LinkedHashMap<>();
        for (ContextRow row : rows) {
            if (row.personId() != null) {
                members.put(row.personPublicId(), row.personId());
            }
        }
        return new Context(rows.get(0).groupId(), members);
    }

    void requireMembers(UUID sub, Context context, Collection<UUID> named) {
        Set<UUID> outside = new LinkedHashSet<>();
        for (UUID id : named) {
            if (!context.members().containsKey(id)) {
                outside.add(id);
            }
        }
        if (outside.isEmpty()) {
            return;
        }
        if (people.findAllByOwnerSubAndPublicIdIn(sub, outside).size() != outside.size()) {
            throw Problems.personNotFound();
        }
        throw Problems.personNotInGroup();
    }
}

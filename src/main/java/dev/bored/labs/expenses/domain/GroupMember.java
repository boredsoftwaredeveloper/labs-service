package dev.bored.labs.expenses.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * A person belonging to a group. Like every entity here it holds plain ids and no associations, so no query can follow a
 * relation into another owner's rows. The key is assigned, so the entity says when it is new: otherwise {@code save}
 * would select each row first, and adding members could not be batched.
 */
@Entity
@Table(schema = "expenses", name = "group_member")
@IdClass(GroupMemberId.class)
public class GroupMember implements Persistable<GroupMemberId> {

    @Id
    @Column(name = "group_id", nullable = false, updatable = false)
    private Long groupId;

    @Id
    @Column(name = "person_id", nullable = false, updatable = false)
    private Long personId;

    @Column(name = "owner_sub", nullable = false, updatable = false)
    private UUID ownerSub;

    @Transient
    private boolean isNew = true;

    protected GroupMember() {}

    public GroupMember(UUID ownerSub, Long groupId, Long personId) {
        this.ownerSub = ownerSub;
        this.groupId = groupId;
        this.personId = personId;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public GroupMemberId getId() { return new GroupMemberId(groupId, personId); }

    @Override
    public boolean isNew() { return isNew; }
}

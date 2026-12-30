package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.DuplicateMembershipDataException;
import com.enalab.igreja.auth.domain.Membership;
import com.enalab.igreja.auth.domain.MembershipRepository;
import com.enalab.igreja.auth.infrastructure.persistence.MembershipEntity;
import com.enalab.igreja.auth.infrastructure.persistence.MembershipNotificationEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class MembershipRepositoryImpl implements MembershipRepository {
    private final MembershipCrudRepository memberships;
    private final MembershipNotificationCrudRepository notifications;
    private final OrganizationCrudRepository organizations;
    private final UserCrudRepository users;

    @Override
    public List<Membership> findOwn(UUID userId) {
        return memberships.findOwn(userId).stream().map(MembershipEntity::toDomain).toList();
    }

    @Override
    public List<Membership> findVisible(UUID actorId, boolean global, UUID organizationId, Membership.Status status) {
        return memberships.findVisible(actorId, global, organizationId, status)
                .stream().map(MembershipEntity::toDomain).toList();
    }

    @Override
    public Optional<Membership> findById(UUID id) {
        return memberships.findById(id).map(MembershipEntity::toDomain);
    }

    @Override
    public Optional<UUID> findOrganizationId(UUID id) {
        return memberships.findOrganizationId(id);
    }

    @Override
    public Optional<Membership> findForUpdate(UUID id) {
        return memberships.findForUpdate(id).map(MembershipEntity::toDomain);
    }

    @Override
    public boolean isCoordinator(UUID userId, UUID organizationId) {
        return memberships.existsByUser_IdAndOrganization_IdAndStatusAndRoleInAndUser_DeletedAtIsNull(userId, organizationId,
                Membership.Status.APPROVED, java.util.List.of(Membership.Role.COORDINATOR, Membership.Role.LEADER));
    }

    @Override
    public Membership request(UUID userId, UUID organizationId, Instant requestedAt) {
        var membership = MembershipEntity.builder()
                .id(UUID.randomUUID())
                .user(users.getReferenceById(userId))
                .organization(organizations.getReferenceById(organizationId))
                .status(Membership.Status.PENDING)
                .requestedAt(requestedAt)
                .build();
        try {
            membership = memberships.saveAndFlush(membership);
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraints.isDuplicate(ex)) {
                throw new DuplicateMembershipDataException(ex);
            }
            throw ex;
        }
        notifications.save(new MembershipNotificationEntity(UUID.randomUUID(), membership, requestedAt));
        return membership.toDomain();
    }

    @Override
    public Membership approve(UUID id, UUID approver, Instant approvedAt) {
        var membership = memberships.getReferenceById(id);
        membership.approve(approver, approvedAt);
        return membership.toDomain();
    }

    @Override
    public Membership changeRole(UUID id, Membership.Role role) {
        var membership = memberships.getReferenceById(id);
        membership.changeRole(role);
        return membership.toDomain();
    }

    @Override
    public List<Membership.Notification> findNotifications(UUID actorId, boolean global) {
        return notifications.findVisible(actorId, global).stream().map(MembershipNotificationEntity::toDomain).toList();
    }
}

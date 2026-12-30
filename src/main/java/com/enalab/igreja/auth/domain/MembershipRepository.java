package com.enalab.igreja.auth.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MembershipRepository {
    List<Membership> findOwn(UUID userId);
    List<Membership> findVisible(UUID actorId, boolean global, UUID organizationId, Membership.Status status);
    Optional<Membership> findById(UUID id);
    Optional<UUID> findOrganizationId(UUID id);
    Optional<Membership> findForUpdate(UUID id);
    boolean isCoordinator(UUID userId, UUID organizationId);
    Membership request(UUID userId, UUID organizationId, Instant requestedAt);
    Membership approve(UUID id, UUID approver, Instant approvedAt);
    Membership changeRole(UUID id, Membership.Role role);
    List<Membership.Notification> findNotifications(UUID actorId, boolean global);
}

package com.enalab.igreja.auth.domain;

import java.time.Instant;
import java.util.UUID;

public record Membership(UUID id, UUID userId, String username, Organization organization, Status status,
                         Role role, Instant requestedAt, Instant approvedAt, UUID approvedBy, boolean active) {
    public enum Status { PENDING, APPROVED }
    public enum Role { MEMBER, COORDINATOR, LEADER }

    public record Notification(UUID id, Instant createdAt, Membership membership) {}
}

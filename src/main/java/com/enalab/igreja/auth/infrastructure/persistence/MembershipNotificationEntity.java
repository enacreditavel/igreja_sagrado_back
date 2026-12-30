package com.enalab.igreja.auth.infrastructure.persistence;

import com.enalab.igreja.auth.domain.Membership;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "membership_notifications")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MembershipNotificationEntity {
    @Id
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id", unique = true)
    private MembershipEntity membership;

    @Column(nullable = false)
    private Instant createdAt;

    public Membership.Notification toDomain() {
        return new Membership.Notification(id, createdAt, membership.toDomain());
    }
}

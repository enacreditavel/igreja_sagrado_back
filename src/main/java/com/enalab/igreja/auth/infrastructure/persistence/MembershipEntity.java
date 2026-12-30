package com.enalab.igreja.auth.infrastructure.persistence;

import com.enalab.igreja.auth.domain.Membership;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "organization_memberships")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
public class MembershipEntity {
    @Id
    @Getter
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id")
    private OrganizationEntity organization;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private Membership.Status status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 16)
    private Membership.Role role;

    @Column(nullable = false)
    private Instant requestedAt;

    private Instant approvedAt;
    private UUID approvedBy;

    public void approve(UUID approver, Instant time) {
        status = Membership.Status.APPROVED;
        role = Membership.Role.MEMBER;
        approvedAt = time;
        approvedBy = approver;
    }

    public void changeRole(Membership.Role updatedRole) {
        role = updatedRole;
    }

    public Membership toDomain() {
        boolean deleted = user.getDeletedAt() != null;
        return new Membership(id, user.getId(), deleted ? "Conta excluída" : user.getUsername(),
                organization.toDomain(), status, role, requestedAt, approvedAt, approvedBy,
                status == Membership.Status.APPROVED && !deleted);
    }
}

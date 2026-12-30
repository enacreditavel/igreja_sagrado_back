package com.enalab.igreja.auth.infrastructure.persistence;

import com.enalab.igreja.auth.domain.Organization;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "organizations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class OrganizationEntity {
    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 32)
    private Organization.Type type;

    private UUID musicMinistryId;
    private UUID movementId;

    @Column(nullable = false)
    private boolean active;

    public static OrganizationEntity from(Organization organization) {
        return new OrganizationEntity(organization.id(), organization.name(), organization.type(),
                organization.musicMinistryId(), organization.movementId(), organization.active());
    }

    public void update(Organization organization) {
        name = organization.name();
        movementId = organization.movementId();
        active = organization.active();
    }

    public Organization toDomain() {
        return new Organization(id, name, type, musicMinistryId, movementId, active);
    }
}

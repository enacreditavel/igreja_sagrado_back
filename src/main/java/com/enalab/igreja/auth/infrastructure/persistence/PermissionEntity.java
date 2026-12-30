package com.enalab.igreja.auth.infrastructure.persistence;

import com.enalab.igreja.auth.domain.Permission;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "permissions")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PermissionEntity {
    @Id
    @EqualsAndHashCode.Include
    private UUID permissionEntityId;

    @Column(unique = true, nullable = false)
    private String name;

    public static PermissionEntity from(Permission permission){
        return PermissionEntity.builder()
                .permissionEntityId(permission.permissionId().id())
                .name(permission.name())
                .build();
    }

    public Permission toDomain(){
        return Permission.create(this.permissionEntityId, this.name);
    }
}

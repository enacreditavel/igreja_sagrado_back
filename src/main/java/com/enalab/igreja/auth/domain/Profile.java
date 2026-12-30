package com.enalab.igreja.auth.domain;

import lombok.Builder;
import lombok.Getter;

import java.util.HashSet;
import java.util.Set;

@Builder
@Getter
public class Profile {
    public static final String ADMIN_NAME = "ADMIN";
    private ProfileId profileId;

    private String name; // nome do perfil, ex: "ADMIN", "USER"

    @Builder.Default
    private Set<Permission> permissions = new HashSet<>();

    public void addPermission(Permission permission) {
        this.permissions.add(permission);
    }

    public boolean isProtected() {
        return ADMIN_NAME.equalsIgnoreCase(name) || permissions.stream().anyMatch(Permission::isProtected);
    }

    public void replacePermissions(Set<Permission> updatedPermissions) {
        permissions = new HashSet<>(updatedPermissions);
    }

    public void removePermission(String permissionName) {
        this.permissions.stream().filter(permission -> permission.name().equals(permissionName)).findFirst().ifPresent(this.permissions::remove);
    }
}

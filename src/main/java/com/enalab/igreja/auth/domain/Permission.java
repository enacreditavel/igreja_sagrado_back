package com.enalab.igreja.auth.domain;

import java.util.Locale;
import java.util.UUID;

public record Permission(PermissionId permissionId, String name) {
    public static final String ADMIN_AUTHORITY = "HOMELANDER";

    public boolean isProtected() {
        return ADMIN_AUTHORITY.equals(name);
    }
    public static Permission create(UUID id, String name) {
        return new Permission(PermissionId.generate(id),name.toUpperCase(Locale.ROOT).trim());
    }
    public static Permission create(String name) {
        return new Permission(PermissionId.generate(),name.toUpperCase(Locale.ROOT).trim());
    }
}

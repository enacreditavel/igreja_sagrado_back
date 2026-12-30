package com.enalab.igreja.auth.domain;

import java.util.List;
import java.util.Set;

public interface PermissionRepository {
    List<Permission> findAll();
    List<Permission> findAllByIds(Set<PermissionId> ids);
}

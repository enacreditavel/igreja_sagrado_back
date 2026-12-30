package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.Permission;
import com.enalab.igreja.auth.domain.PermissionId;
import com.enalab.igreja.auth.domain.PermissionRepository;
import com.enalab.igreja.auth.infrastructure.persistence.PermissionEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Set;

@Repository
@RequiredArgsConstructor
class PermissionRepositoryImpl implements PermissionRepository {
    private final PermissionCrudRepository permissions;

    @Override
    public List<Permission> findAll() {
        return permissions.findAll(Sort.by("name")).stream().map(PermissionEntity::toDomain).toList();
    }

    @Override
    public List<Permission> findAllByIds(Set<PermissionId> ids) {
        return permissions.findAllById(ids.stream().map(PermissionId::id).toList())
                .stream().map(PermissionEntity::toDomain).toList();
    }
}

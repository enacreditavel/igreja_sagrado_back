package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.infrastructure.persistence.PermissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PermissionCrudRepository extends JpaRepository<PermissionEntity, UUID> {
}

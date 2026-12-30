package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.infrastructure.persistence.OrganizationEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface OrganizationCrudRepository extends JpaRepository<OrganizationEntity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from OrganizationEntity o where o.id = :id")
    Optional<OrganizationEntity> findForUpdate(@Param("id") UUID id);

    boolean existsByTypeAndMovementIdAndActiveTrue(Organization.Type type, UUID movementId);
}

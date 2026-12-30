package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.Membership;
import com.enalab.igreja.auth.infrastructure.persistence.MembershipEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface MembershipCrudRepository extends JpaRepository<MembershipEntity, UUID> {
    @Query("""
            select m from MembershipEntity m
            join fetch m.user join fetch m.organization
            where m.user.id = :userId order by m.requestedAt desc, m.id
            """)
    List<MembershipEntity> findOwn(@Param("userId") UUID userId);

    @Query("""
            select m from MembershipEntity m
            join fetch m.user join fetch m.organization
            where (:organizationId is null or m.organization.id = :organizationId)
              and (:status is null or m.status = :status)
              and (:global = true or m.user.id = :actorId or exists (
                  select coordinator.id from MembershipEntity coordinator
                  where coordinator.organization.id = m.organization.id and coordinator.user.id = :actorId
                    and coordinator.status = APPROVED and (coordinator.role = COORDINATOR or coordinator.role = LEADER) and coordinator.user.deletedAt is null
              ))
            order by m.requestedAt desc, m.id
            """)
    List<MembershipEntity> findVisible(@Param("actorId") UUID actorId, @Param("global") boolean global,
            @Param("organizationId") UUID organizationId, @Param("status") Membership.Status status);

    @Query("select m.organization.id from MembershipEntity m where m.id = :id")
    Optional<UUID> findOrganizationId(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from MembershipEntity m where m.id = :id")
    Optional<MembershipEntity> findForUpdate(@Param("id") UUID id);

    boolean existsByUser_IdAndOrganization_IdAndStatusAndRoleInAndUser_DeletedAtIsNull(UUID userId, UUID organizationId,
            Membership.Status status, java.util.Collection<Membership.Role> roles);
}

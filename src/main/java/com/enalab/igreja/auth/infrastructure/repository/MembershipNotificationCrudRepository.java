package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.infrastructure.persistence.MembershipNotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

interface MembershipNotificationCrudRepository extends JpaRepository<MembershipNotificationEntity, UUID> {
    @Query("""
            select notice from MembershipNotificationEntity notice
            join fetch notice.membership m join fetch m.user join fetch m.organization
            where :global = true or exists (
                select coordinator.id from MembershipEntity coordinator
                where coordinator.organization.id = m.organization.id and coordinator.user.id = :actorId
                  and coordinator.status = APPROVED and (coordinator.role = COORDINATOR or coordinator.role = LEADER) and coordinator.user.deletedAt is null
            )
            order by notice.createdAt desc, notice.id
            """)
    List<MembershipNotificationEntity> findVisible(@Param("actorId") UUID actorId, @Param("global") boolean global);
}

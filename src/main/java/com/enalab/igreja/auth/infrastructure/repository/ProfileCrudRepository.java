package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.infrastructure.persistence.ProfileEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ProfileCrudRepository extends JpaRepository<ProfileEntity, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ProfileEntity p where p.id = :id")
    Optional<ProfileEntity> findForPermissionUpdate(@Param("id") UUID id);

}

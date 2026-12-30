package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.infrastructure.persistence.UserEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserCrudRepository extends JpaRepository<UserEntity, UUID> {
    Optional<UserEntity> findByUsernameAndDeletedAtIsNull(String username);
    Optional<UserEntity> findByIdAndDeletedAtIsNull(UUID id);
    List<UserEntity> findAllByDeletedAtIsNull(Sort sort);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserEntity u where u.id = :id and u.deletedAt is null")
    Optional<UserEntity> findForProfileUpdate(@Param("id") UUID id);

    @Modifying
    @Query("""
            update UserEntity u
               set u.password = :passwordHash, u.passwordVersion = u.passwordVersion + 1
             where u.id = :id and u.deletedAt is null
            """)
    int replacePassword(@Param("id") UUID id, @Param("passwordHash") String passwordHash);
}

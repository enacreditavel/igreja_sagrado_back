package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.Profile;
import com.enalab.igreja.auth.domain.ProfileId;
import com.enalab.igreja.auth.domain.ProfileNameAlreadyExistsException;
import com.enalab.igreja.auth.domain.ProfileRepository;
import com.enalab.igreja.auth.infrastructure.persistence.ProfileEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
@RequiredArgsConstructor
class ProfileRepositoryImpl implements ProfileRepository {
    private final ProfileCrudRepository profiles;
    private final PermissionCrudRepository permissions;

    @Override
    public List<Profile> findAll() {
        return profiles.findAll(Sort.by("name")).stream().map(ProfileEntity::toDomain).toList();
    }

    @Override
    public List<Profile> findAllByIds(Set<ProfileId> ids) {
        return profiles.findAllById(ids.stream().map(ProfileId::id).toList())
                .stream().map(ProfileEntity::toDomain).toList();
    }

    @Override
    public Optional<Profile> findForPermissionUpdate(ProfileId id) {
        return profiles.findForPermissionUpdate(id.id()).map(ProfileEntity::toDomain);
    }

    @Override
    public void create(Profile profile) {
        var entity = ProfileEntity.from(profile);
        entity.replacePermissions(permissions.findAllById(profile.getPermissions().stream()
                .map(permission -> permission.permissionId().id()).toList()));
        try {
            profiles.saveAndFlush(entity);
        } catch (DataIntegrityViolationException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException sql
                    && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState()))) {
                throw new ProfileNameAlreadyExistsException(ex);
            }
            throw ex;
        }
    }

    @Override
    public void replacePermissions(Profile profile) {
        var entity = profiles.getReferenceById(profile.getProfileId().id());
        entity.replacePermissions(permissions.findAllById(profile.getPermissions().stream()
                .map(permission -> permission.permissionId().id()).toList()));
    }
}

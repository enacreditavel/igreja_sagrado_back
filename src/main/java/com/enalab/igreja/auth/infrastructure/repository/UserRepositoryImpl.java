package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.domain.User;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.domain.UserRepository;
import com.enalab.igreja.auth.domain.UsernameAlreadyExistsException;
import com.enalab.igreja.auth.infrastructure.persistence.PermissionEntity;
import com.enalab.igreja.auth.infrastructure.persistence.ProfileEntity;
import com.enalab.igreja.auth.infrastructure.persistence.UserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
class UserRepositoryImpl implements UserRepository {
    private final UserCrudRepository users;
    private final ProfileCrudRepository profiles;
    private final PermissionCrudRepository permissions;

    @Override
    public Optional<User> findByUsername(String username) {
        return users.findByUsernameAndDeletedAtIsNull(username).map(UserEntity::toDomain);
    }

    @Override
    public Optional<User> findById(UserId id) {
        return users.findByIdAndDeletedAtIsNull(id.id()).map(UserEntity::toDomain);
    }

    @Override
    public Optional<User> findForProfileUpdate(UserId id) {
        return users.findForProfileUpdate(id.id()).map(UserEntity::toDomain);
    }

    @Override
    public void replaceProfiles(User user) {
        var entity = users.getReferenceById(user.getUserId().id());
        entity.replaceProfiles(profiles.findAllById(user.getProfiles().stream()
                .map(profile -> profile.getProfileId().id()).toList()));
    }

    @Override
    public void anonymize(UserId id, Instant now) {
        users.getReferenceById(id.id()).anonymize(now);
    }

    @Override
    public User changeParishRole(UserId id, ParishRole parishRole) {
        var entity = users.getReferenceById(id.id());
        entity.changeParishRole(parishRole);
        return entity.toDomain();
    }

    @Override
    public Optional<User> updateName(UserId id, String name) {
        return users.findForProfileUpdate(id.id()).map(entity -> {
            entity.rename(name);
            return entity.toDomain();
        });
    }

    @Override
    public void updateAddress(UserId id, String address) {
        users.getReferenceById(id.id()).changeAddress(address);
    }

    @Override
    public void updateContact(UserId id, com.enalab.igreja.auth.domain.RegistrationChannel channel, String destination) {
        users.getReferenceById(id.id()).changeContact(channel, destination);
    }

    @Override
    public List<User> findAll() {
        return users.findAllByDeletedAtIsNull(Sort.by("username")).stream().map(UserEntity::toDomain).toList();
    }

    @Override
    public void create(User user) {
        try {
            users.saveAndFlush(UserEntity.from(user));
        } catch (DataIntegrityViolationException ex) {
            if (ex.getMostSpecificCause() instanceof SQLException sql
                    && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState()))) {
                throw new UsernameAlreadyExistsException(ex);
            }
            throw ex;
        }
    }

    @Override
    public boolean replacePassword(UserId id, String passwordHash) {
        return users.replacePassword(id.id(), passwordHash) == 1;
    }

    @Override
    public boolean hasUsers() {
        return users.count() > 0;
    }

    @Override
    public void saveFirstAdministrator(User user) {
        for (var profile : user.getProfiles()) {
            for (var permission : profile.getPermissions()) {
                permissions.save(PermissionEntity.from(permission));
            }
            profiles.save(ProfileEntity.from(profile));
        }
        users.save(UserEntity.from(user));
    }
}

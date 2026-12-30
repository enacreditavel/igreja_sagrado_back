package com.enalab.igreja.auth.domain;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface ProfileRepository {
    List<Profile> findAll();
    List<Profile> findAllByIds(Set<ProfileId> ids);
    Optional<Profile> findForPermissionUpdate(ProfileId id);
    void create(Profile profile);
    void replacePermissions(Profile profile);
}

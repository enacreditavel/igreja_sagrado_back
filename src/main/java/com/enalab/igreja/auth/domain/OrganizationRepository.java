package com.enalab.igreja.auth.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationRepository {
    List<Organization> findAll();
    boolean hasActiveMusicalGroup(UUID movementId);
    Organization update(Organization organization);
    List<Organization> findAllByIds(Collection<UUID> ids);
    Optional<Organization> findById(UUID id);
    boolean lock(UUID id);
    Organization create(Organization organization);
}

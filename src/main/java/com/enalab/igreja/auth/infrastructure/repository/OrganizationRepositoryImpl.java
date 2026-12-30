package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.DuplicateMembershipDataException;
import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.domain.OrganizationRepository;
import com.enalab.igreja.auth.infrastructure.persistence.OrganizationEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class OrganizationRepositoryImpl implements OrganizationRepository {
    private final OrganizationCrudRepository organizations;

    @Override
    public List<Organization> findAll() {
        return organizations.findAll(Sort.by("name", "id")).stream().map(OrganizationEntity::toDomain).toList();
    }

    @Override
    public List<Organization> findAllByIds(Collection<UUID> ids) {
        return organizations.findAllById(ids).stream().map(OrganizationEntity::toDomain).toList();
    }

    @Override
    public Optional<Organization> findById(UUID id) {
        return organizations.findById(id).map(OrganizationEntity::toDomain);
    }

    @Override
    public boolean lock(UUID id) {
        return organizations.findForUpdate(id).isPresent();
    }

    @Override
    public boolean hasActiveMusicalGroup(UUID movementId) {
        return organizations.existsByTypeAndMovementIdAndActiveTrue(Organization.Type.MUSIC_GROUP, movementId);
    }

    @Override
    public Organization update(Organization organization) {
        var entity = organizations.getReferenceById(organization.id());
        entity.update(organization);
        return persist(entity);
    }

    @Override
    public Organization create(Organization organization) {
        return persist(OrganizationEntity.from(organization));
    }

    private Organization persist(OrganizationEntity entity) {
        try {
            return organizations.saveAndFlush(entity).toDomain();
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraints.isDuplicate(ex)) {
                throw new DuplicateMembershipDataException(ex);
            }
            throw ex;
        }
    }
}

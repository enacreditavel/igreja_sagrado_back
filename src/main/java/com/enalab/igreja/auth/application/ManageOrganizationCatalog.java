package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.domain.OrganizationRepository;
import com.enalab.igreja.auth.domain.ParishRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.enalab.igreja.auth.application.MembershipAccessException.Kind.*;

@Service
@RequiredArgsConstructor
public class ManageOrganizationCatalog {
    private final OrganizationRepository organizations;

    @Transactional(readOnly = true)
    public List<Organization> list(Organization.Type type, Boolean active, AccessActor actor) {
        requireSuperuser(actor);
        return organizations.findAll().stream()
                .filter(organization -> (type == null || organization.type() == type)
                        && (active == null || organization.active() == active))
                .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Organization edit(UUID id, String name, UUID movementId, AccessActor actor) {
        requireSuperuser(actor);
        var current = lock(id);
        if (movementId != null && (current.type() != Organization.Type.MUSIC_GROUP
                || organizations.findById(movementId)
                        .filter(o -> o.type() == Organization.Type.MOVEMENT && o.active()).isEmpty())) {
            throw new MembershipAccessException(INVALID);
        }
        return organizations.update(new Organization(id, name.strip(), current.type(), current.musicMinistryId(),
                movementId, current.active()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Organization changeState(UUID id, boolean active, AccessActor actor) {
        requireSuperuser(actor);
        var current = lock(id);
        if (current.active() == active) {
            return current;
        }
        if (!active && (Organization.MUSIC_MINISTRY_ID.equals(id)
                || organizations.hasActiveMusicalGroup(id))) {
            throw new MembershipAccessException(CONFLICT);
        }
        if (active && current.movementId() != null && organizations.findById(current.movementId())
                .filter(Organization::active).isEmpty()) {
            throw new MembershipAccessException(CONFLICT);
        }
        return organizations.update(new Organization(id, current.name(), current.type(), current.musicMinistryId(),
                current.movementId(), active));
    }

    private Organization lock(UUID id) {
        if (!organizations.lock(Organization.MUSIC_MINISTRY_ID) || !organizations.lock(id)) {
            throw new MembershipAccessException(NOT_FOUND);
        }
        return organizations.findById(id).orElseThrow(() -> new MembershipAccessException(NOT_FOUND));
    }

    private void requireSuperuser(AccessActor actor) {
        if (actor.parishRole() != ParishRole.SUPERUSER) {
            throw new MembershipAccessException(FORBIDDEN);
        }
    }
}

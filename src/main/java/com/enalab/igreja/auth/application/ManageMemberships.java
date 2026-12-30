package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.Membership;
import com.enalab.igreja.auth.domain.MembershipRepository;
import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.domain.OrganizationRepository;
import com.enalab.igreja.auth.domain.ParishRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.enalab.igreja.auth.application.MembershipAccessException.Kind.*;

@Service
@RequiredArgsConstructor
public class ManageMemberships {
    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;

    @Transactional(readOnly = true)
    public List<Organization> listOrganizations() {
        return organizations.findAll().stream().filter(Organization::active).toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Organization createOrganization(String name, Organization.Type type, UUID movementId, AccessActor actor) {
        requireManager(actor);
        organizations.lock(Organization.MUSIC_MINISTRY_ID);
        if (movementId != null && (type != Organization.Type.MUSIC_GROUP
                || organizations.findById(movementId).filter(o -> o.type() == Organization.Type.MOVEMENT && o.active()).isEmpty())) {
            throw new MembershipAccessException(INVALID);
        }
        UUID ministryId = type == Organization.Type.MUSIC_GROUP ? Organization.MUSIC_MINISTRY_ID : null;
        return organizations.create(new Organization(UUID.randomUUID(), name.strip(), type, ministryId, movementId, true));
    }

    @Transactional
    public void requestAtRegistration(UUID userId, Set<UUID> organizationIds) {
        if (organizationIds == null || organizationIds.isEmpty()) {
            return;
        }
        validateActiveSelection(organizationIds);
        requestPreviouslySelected(userId, organizationIds);
    }

    @Transactional(readOnly = true)
    public void validateActiveSelection(Set<UUID> organizationIds) {
        if (organizations.findAllByIds(organizationIds).stream().filter(Organization::active).count()
                != organizationIds.size()) {
            throw new MembershipAccessException(INVALID);
        }
    }

    @Transactional
    public void requestPreviouslySelected(UUID userId, Set<UUID> organizationIds) {
        if (organizationIds.isEmpty()) {
            return;
        }
        var now = Instant.now();
        organizationIds.stream().sorted().forEach(id -> memberships.request(userId, id, now));
    }

    @Transactional
    public Membership requestForSelf(UUID organizationId, AccessActor actor) {
        var organization = organizations.findById(organizationId).orElseThrow(() -> new MembershipAccessException(NOT_FOUND));
        if (!organization.active()) {
            throw new MembershipAccessException(CONFLICT);
        }
        return memberships.request(actor.id(), organizationId, Instant.now());
    }

    @Transactional(readOnly = true)
    public List<Membership> list(AccessActor actor, UUID organizationId, Membership.Status status) {
        return memberships.findVisible(actor.id(), actor.managesAccounts(), organizationId, status);
    }

    @Transactional(readOnly = true)
    public List<Membership> listOwn(UUID userId) {
        return memberships.findOwn(userId);
    }

    @Transactional(readOnly = true)
    public Membership get(UUID id, AccessActor actor) {
        var membership = memberships.findById(id).orElseThrow(() -> new MembershipAccessException(NOT_FOUND));
        if (!actor.managesAccounts() && !actor.id().equals(membership.userId())
                && !memberships.isCoordinator(actor.id(), membership.organization().id())) {
            throw new MembershipAccessException(FORBIDDEN);
        }
        return membership;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Membership approve(UUID id, AccessActor actor) {
        var membership = lockMembership(id);
        if (!actor.managesAccounts() && !memberships.isCoordinator(actor.id(), membership.organization().id())) {
            throw new MembershipAccessException(FORBIDDEN);
        }
        if (membership.status() == Membership.Status.APPROVED) {
            return membership;
        }
        return memberships.approve(id, actor.id(), Instant.now());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Membership changeRole(UUID id, Membership.Role role, AccessActor actor) {
        requireManager(actor);
        var membership = lockMembership(id);
        if (!membership.active()) {
            throw new MembershipAccessException(CONFLICT);
        }
        boolean musical = membership.organization().type() == Organization.Type.MUSIC_GROUP;
        if (!musical && role == Membership.Role.LEADER) {
            throw new MembershipAccessException(INVALID);
        }
        return memberships.changeRole(id, musical && role == Membership.Role.COORDINATOR
                ? Membership.Role.LEADER : role);
    }

    @Transactional(readOnly = true)
    public List<Membership.Notification> notifications(AccessActor actor) {
        return memberships.findNotifications(actor.id(), actor.parishRole() == ParishRole.SUPERUSER);
    }

    private Membership lockMembership(UUID id) {
        var organizationId = memberships.findOrganizationId(id)
                .orElseThrow(() -> new MembershipAccessException(NOT_FOUND));
        if (!organizations.lock(organizationId)) {
            throw new MembershipAccessException(NOT_FOUND);
        }
        return memberships.findForUpdate(id).orElseThrow(() -> new MembershipAccessException(NOT_FOUND));
    }

    private void requireManager(AccessActor actor) {
        if (!actor.managesAccounts()) {
            throw new MembershipAccessException(FORBIDDEN);
        }
    }
}

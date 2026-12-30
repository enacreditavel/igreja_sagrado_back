package com.enalab.igreja.auth;

import com.enalab.igreja.auth.domain.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CalendarDirectory {
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final OrganizationRepository organizations;

    public Optional<Actor> actor(String username) {
        return users.findByUsername(username).map(user -> {
            var id = user.getUserId().id();
            var links = memberships.findOwn(id).stream().filter(membership -> membership.active()
                            && membership.organization().active())
                    .collect(Collectors.toUnmodifiableMap(m -> m.organization().id(), m -> m.role().name()));
            return new Actor(id, displayName(user), user.getParishRole().name(), links);
        });
    }

    public Optional<Person> person(UUID id) {
        return users.findById(UserId.generate(id)).map(user -> new Person(id, displayName(user)));
    }

    public List<Person> search(String query) {
        return search(query, user -> true);
    }

    public List<Person> searchMembers(UUID organization, String query) {
        var eligible = members(organization, false);
        return search(query, user -> eligible.contains(user.getUserId().id()));
    }

    private List<Person> search(String query, java.util.function.Predicate<User> eligible) {
        String key = query.toLowerCase(Locale.ROOT);
        return users.findAll().stream().filter(eligible).filter(user -> user.getName().toLowerCase(Locale.ROOT).contains(key)
                || user.getUsername().toLowerCase(Locale.ROOT).contains(key)).limit(50)
                .map(user -> new Person(user.getUserId().id(), displayName(user))).toList();
    }

    private static String displayName(User user) {
        return user.getName().isBlank() ? user.getUsername() : user.getName();
    }

    public Optional<Group> organization(UUID id) {
        return organizations.findById(id).filter(Organization::active)
                .map(org -> new Group(org.id(), org.type().name()));
    }

    public Set<UUID> members(UUID id, boolean leadersOnly) {
        if (organization(id).isEmpty()) return Set.of();
        return memberships.findVisible(id, true, id, Membership.Status.APPROVED).stream()
                .filter(Membership::active)
                .filter(m -> !leadersOnly || m.role() == Membership.Role.COORDINATOR || m.role() == Membership.Role.LEADER)
                .map(Membership::userId).collect(Collectors.toSet());
    }

    public Set<UUID> superusers() {
        return users.findAll().stream().filter(u -> u.getParishRole() == ParishRole.SUPERUSER)
                .map(u -> u.getUserId().id()).collect(Collectors.toSet());
    }

    public List<UUID> activeAccountIds() {
        return users.findAll().stream().map(user -> user.getUserId().id()).toList();
    }

    public List<MembershipNotice> membershipNotices(Actor actor) {
        return memberships.findNotifications(actor.id(), actor.superuser()).stream().map(notice ->
                new MembershipNotice(notice.id(), notice.membership().id(),
                        notice.membership().organization().name(), notice.createdAt())).toList();
    }

    public record Person(UUID id, String name) {}
    public record MembershipNotice(UUID id, UUID requestId, String organizationName, java.time.Instant createdAt) {}
    public record Group(UUID id, String type) {}
    public record Actor(UUID id, String name, String role, Map<UUID,String> organizations) {
        public boolean superuser() { return "SUPERUSER".equals(role); }
        public boolean secretary() { return "ADMIN".equals(role); }
        public boolean manager() { return superuser() || secretary(); }
        public boolean member(UUID organization) { return organization != null && organizations.containsKey(organization); }
        public boolean leads(UUID organization) {
            if (organization == null) return false;
            String role = organizations.get(organization);
            return "COORDINATOR".equals(role) || "LEADER".equals(role);
        }
    }
}

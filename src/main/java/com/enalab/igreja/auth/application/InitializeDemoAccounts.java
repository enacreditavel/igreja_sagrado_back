package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.Membership;
import com.enalab.igreja.auth.domain.MembershipRepository;
import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.domain.OrganizationRepository;
import com.enalab.igreja.auth.domain.User;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.domain.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@Profile("first-login-local & dev-h2")
@RequiredArgsConstructor
class InitializeDemoAccounts implements InitializeAdministrator.DemoAccounts {
    private static final UUID LITURGY = UUID.fromString("de3463be-4344-4b2c-9a06-c8680a431341");
    private static final UUID EUCHARIST = UUID.fromString("de3463be-4344-4b2c-9a06-c8680a431343");

    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final UserRepository users;
    private final PasswordEncoder passwords;

    @Override
    public void create(UUID approver) {
        var welcome = createOrganization("Pastoral da Acolhida", Organization.Type.PASTORAL, null);
        var rosary = createOrganization("Terço dos Homens", Organization.Type.MOVEMENT, null);
        var ejc = createOrganization("EJC", Organization.Type.MOVEMENT, null);
        var rosaryChoir = createOrganization("Grupo Musical do Terço dos Homens", Organization.Type.MUSIC_GROUP, rosary.id());
        var ejcChoir = createOrganization("Grupo Musical do EJC", Organization.Type.MUSIC_GROUP, ejc.id());
        var motherQueen = createOrganization("Mãe Rainha", Organization.Type.MUSIC_GROUP, null);
        var groups = List.of(
                new Group("musica", organizations.findById(Organization.MUSIC_MINISTRY_ID).orElseThrow()),
                new Group("liturgia", organizations.findById(LITURGY).orElseThrow()),
                new Group("euca", organizations.findById(EUCHARIST).orElseThrow()),
                new Group("acolhida", welcome), new Group("terco", rosary), new Group("ejc", ejc),
                new Group("terco_musica", rosaryChoir), new Group("ejc_musica", ejcChoir),
                new Group("mae_rainha", motherQueen));
        var now = Instant.now();
        for (var group : groups) {
            boolean musical = group.organization().type() == Organization.Type.MUSIC_GROUP;
            createMember(group, musical ? "lider" : "coord",
                    musical ? Membership.Role.LEADER : Membership.Role.COORDINATOR, approver, now);
            for (int i = 1; i <= 3; i++) {
                createMember(group, "int_" + i, Membership.Role.MEMBER, approver, now);
            }
        }
    }

    private Organization createOrganization(String name, Organization.Type type, UUID movementId) {
        UUID ministry = type == Organization.Type.MUSIC_GROUP ? Organization.MUSIC_MINISTRY_ID : null;
        return organizations.create(new Organization(UUID.randomUUID(), name, type, ministry, movementId, true));
    }

    private void createMember(Group group, String suffix, Membership.Role role, UUID approver, Instant now) {
        String identifier = group.prefix() + "_" + suffix;
        var userId = UserId.generate();
        users.create(User.builder().userId(userId).username(identifier)
                .name(identifier).email("").password(passwords.encode(identifier))
                .createdAt(now).build());
        var membership = memberships.request(userId.id(), group.organization().id(), now);
        memberships.approve(membership.id(), approver, now);
        if (role != Membership.Role.MEMBER) {
            memberships.changeRole(membership.id(), role);
        }
    }

    private record Group(String prefix, Organization organization) {}
}

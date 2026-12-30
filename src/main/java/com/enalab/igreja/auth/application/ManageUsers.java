package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.domain.PasswordPolicy;
import com.enalab.igreja.auth.domain.Profile;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.enalab.igreja.auth.domain.User;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.domain.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ManageUsers {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final ManageMemberships memberships;

    @Transactional(readOnly = true)
    public OwnProfile ownProfile(UserId id) {
        return users.findById(id).map(OwnProfile::from).orElseThrow(UserNotFoundException::new);
    }

    @Transactional
    public OwnProfile updateOwnName(UserId id, String name) {
        return users.updateName(id, name.strip()).map(OwnProfile::from).orElseThrow(UserNotFoundException::new);
    }

    public record OwnProfile(String username, String name, String email, String phone, String address,
                             List<String> editableFields) {
        static OwnProfile from(User user) {
            return new OwnProfile(user.getUsername(), user.getName(), user.getEmail(), user.getPhone(),
                    user.getAddress(), List.of("name"));
        }
    }

    @Transactional(readOnly = true)
    public List<UserOutput> list() {
        return users.findAll().stream().map(UserOutput::from).toList();
    }

    @Transactional
    public UserOutput create(CreateUserInput input) {
        return persistNewAccount(input.name().trim(), input.username().trim().toLowerCase(Locale.ROOT),
                input.email().trim(), input.phone() == null ? null : input.phone().trim(),
                input.address() == null ? null : input.address().trim(), encodePassword(input.password()),
                input.organizationIds());
    }

    private UserOutput persistNewAccount(String name, String username, String email, String phone, String address,
            String passwordHash, Set<UUID> organizationIds) {
        var user = User.builder()
                .userId(UserId.generate())
                .name(name)
                .username(username)
                .email(email)
                .phone(phone)
                .address(address)
                .password(passwordHash)
                .createdAt(Instant.now())
                .build();
        users.create(user);
        memberships.requestAtRegistration(user.getUserId().id(), organizationIds);
        return UserOutput.from(user);
    }

    @Transactional
    public void resetPassword(UserId id, String password) {
        if (!users.replacePassword(id, encodePassword(password))) {
            throw new UserNotFoundException();
        }
    }

    @Transactional
    public void resetPassword(UserId id, String password, AccessActor actor) {
        var target = users.findForProfileUpdate(id).orElseThrow(UserNotFoundException::new);
        if (!actor.managesAccounts() || (actor.parishRole() != ParishRole.SUPERUSER
                && !actor.id().equals(id.id()) && target.getParishRole().managesAccounts())) {
            throw new MembershipAccessException(MembershipAccessException.Kind.FORBIDDEN);
        }
        resetPassword(id, password);
    }

    @Transactional
    public UserOutput changeParishRole(UserId id, ParishRole newRole, AccessActor actor) {
        if (actor.parishRole() != ParishRole.SUPERUSER || newRole == ParishRole.SUPERUSER) {
            throw new MembershipAccessException(MembershipAccessException.Kind.FORBIDDEN);
        }
        var target = users.findForProfileUpdate(id).orElseThrow(UserNotFoundException::new);
        if (target.getParishRole() == ParishRole.SUPERUSER) {
            throw new MembershipAccessException(MembershipAccessException.Kind.CONFLICT);
        }
        return UserOutput.from(users.changeParishRole(id, newRole));
    }

    @Transactional
    public void provisionSuperuser(UserId id) {
        users.findForProfileUpdate(id).orElseThrow(UserNotFoundException::new);
        users.changeParishRole(id, ParishRole.SUPERUSER);
    }

    private String encodePassword(String password) {
        if (!PasswordPolicy.isValid(password)) {
            throw new InvalidPasswordException();
        }
        return passwords.encode(password);
    }

    public record CreateUserInput(String name, String username, String email, String phone, String address,
                                  String password, Set<UUID> organizationIds) {}

    public record UserOutput(UUID id, String name, String username, String email, String phone,
                             String address, List<ProfileSummary> profiles, ParishRole parishRole) {
        static UserOutput from(User user) {
            var profiles = user.getProfiles().stream()
                    .sorted(Comparator.comparing(Profile::getName))
                    .map(profile -> new ProfileSummary(profile.getProfileId().id(), profile.getName(),
                            profile.isProtected()))
                    .toList();
            return new UserOutput(user.getUserId().id(), user.getName(), user.getUsername(), user.getEmail(),
                    user.getPhone(), user.getAddress(), profiles, user.getParishRole());
        }
    }

    public record ProfileSummary(UUID id, String name, @JsonProperty("protected") boolean protectedProfile) {}

    public static final class InvalidPasswordException extends RuntimeException {}
    public static final class UserNotFoundException extends RuntimeException {}
}

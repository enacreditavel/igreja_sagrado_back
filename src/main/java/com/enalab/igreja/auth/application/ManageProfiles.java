package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.Permission;
import com.enalab.igreja.auth.domain.PermissionId;
import com.enalab.igreja.auth.domain.PermissionRepository;
import com.enalab.igreja.auth.domain.Profile;
import com.enalab.igreja.auth.domain.ProfileId;
import com.enalab.igreja.auth.domain.ProfileRepository;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.domain.UserRepository;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ManageProfiles {
    private final ProfileRepository profiles;
    private final PermissionRepository permissions;
    private final UserRepository users;

    @Transactional(readOnly = true)
    public List<PermissionOutput> listPermissions() {
        return permissions.findAll().stream()
                .filter(permission -> !permission.isProtected())
                .map(PermissionOutput::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ProfileOutput> listProfiles() {
        return profiles.findAll().stream().map(ProfileOutput::from).toList();
    }

    @Transactional
    public ProfileOutput createProfile(String name, Set<UUID> permissionIds) {
        String normalizedName = name.trim().toUpperCase(Locale.ROOT);
        if (normalizedName.isEmpty() || normalizedName.length() > 255 || Profile.ADMIN_NAME.equals(normalizedName)) {
            throw new InvalidAccessSelectionException();
        }
        var profile = Profile.builder()
                .profileId(ProfileId.generate())
                .name(normalizedName)
                .permissions(resolvePermissions(permissionIds))
                .build();
        profiles.create(profile);
        return ProfileOutput.from(profile);
    }

    @Transactional
    public ProfileOutput replacePermissions(UUID id, Set<UUID> permissionIds) {
        var profile = profiles.findForPermissionUpdate(ProfileId.generate(id)).orElseThrow(ResourceNotFoundException::new);
        if (profile.isProtected()) {
            throw new InvalidAccessSelectionException();
        }
        profile.replacePermissions(resolvePermissions(permissionIds));
        profiles.replacePermissions(profile);
        return ProfileOutput.from(profile);
    }

    @Transactional
    public ManageUsers.UserOutput replaceUserProfiles(UUID userId, Set<UUID> profileIds) {
        var user = users.findForProfileUpdate(UserId.generate(userId)).orElseThrow(ResourceNotFoundException::new);
        var ids = profileIds.stream().map(ProfileId::generate).collect(Collectors.toSet());
        var selected = profiles.findAllByIds(ids);
        if (selected.size() != ids.size() || selected.stream().anyMatch(Profile::isProtected)) {
            throw new InvalidAccessSelectionException();
        }
        user.replaceAssignableProfiles(selected);
        users.replaceProfiles(user);
        return ManageUsers.UserOutput.from(user);
    }

    private Set<Permission> resolvePermissions(Set<UUID> permissionIds) {
        var ids = permissionIds.stream().map(PermissionId::generate).collect(Collectors.toSet());
        var selected = permissions.findAllByIds(ids);
        if (selected.size() != ids.size() || selected.stream().anyMatch(Permission::isProtected)) {
            throw new InvalidAccessSelectionException();
        }
        return new HashSet<>(selected);
    }

    public record PermissionOutput(UUID id, String name) {
        private static PermissionOutput from(Permission permission) {
            return new PermissionOutput(permission.permissionId().id(), permission.name());
        }
    }

    public record ProfileOutput(UUID id, String name, List<PermissionOutput> permissions, @JsonProperty("protected") boolean protectedProfile) {
        private static ProfileOutput from(Profile profile) {
            return new ProfileOutput(profile.getProfileId().id(), profile.getName(), profile.getPermissions().stream()
                    .sorted(Comparator.comparing(Permission::name))
                    .map(PermissionOutput::from)
                    .toList(), profile.isProtected());
        }
    }

    public static final class InvalidAccessSelectionException extends RuntimeException {}
    public static final class ResourceNotFoundException extends RuntimeException {}
}

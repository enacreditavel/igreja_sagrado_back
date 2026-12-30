package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.ManageProfiles;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('HOMELANDER', 'PARISH_ADMIN')")
@RequiredArgsConstructor
class ProfileController {
    private final ManageProfiles profiles;

    @GetMapping("/permissions")
    ResponseEntity<List<ManageProfiles.PermissionOutput>> permissions() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(profiles.listPermissions());
    }

    @GetMapping("/profiles")
    ResponseEntity<List<ManageProfiles.ProfileOutput>> profiles() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(profiles.listProfiles());
    }

    @PostMapping("/profiles")
    ResponseEntity<ManageProfiles.ProfileOutput> create(@Valid @RequestBody CreateProfileRequest request) {
        var profile = profiles.createProfile(request.name(), request.permissionIds());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(profile);
    }

    @PutMapping("/profiles/{id}/permissions")
    ResponseEntity<ManageProfiles.ProfileOutput> replacePermissions(@PathVariable UUID id,
            @Valid @RequestBody ProfilePermissionsRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(profiles.replacePermissions(id, request.permissionIds()));
    }

    record CreateProfileRequest(@NotBlank @Size(max = 255) String name,
                                @NotNull Set<@NotNull UUID> permissionIds) {}
    record ProfilePermissionsRequest(@NotNull Set<@NotNull UUID> permissionIds) {}
}

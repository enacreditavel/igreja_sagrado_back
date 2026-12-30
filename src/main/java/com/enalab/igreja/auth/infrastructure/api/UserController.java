package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.AccountRegistration;
import com.enalab.igreja.auth.application.ManageProfiles;
import com.enalab.igreja.auth.application.ManageUsers;
import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import com.enalab.igreja.auth.domain.UsernameAlreadyExistsException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.ExceptionHandler;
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
@RequestMapping("/api/v1/users")
@PreAuthorize("hasAnyRole('HOMELANDER', 'PARISH_ADMIN')")
@RequiredArgsConstructor
class UserController {
    private final ManageUsers users;
    private final ManageProfiles profiles;
    private final AccountRegistration registration;

    @GetMapping
    @PreAuthorize("hasAnyRole('HOMELANDER', 'PARISH_ADMIN', 'USER_READ')")
    ResponseEntity<List<ManageUsers.UserOutput>> list() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(users.list());
    }

    @PostMapping
    ResponseEntity<ManageUsers.UserOutput> create(@Valid @RequestBody AccountRegistrationRequest request) {
        var user = registration.create(request.toInput(), false);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(user);
    }

    @PutMapping("/{id}/profiles")
    ResponseEntity<ManageUsers.UserOutput> replaceProfiles(@PathVariable UUID id,
            @Valid @RequestBody UserProfilesRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(profiles.replaceUserProfiles(id, request.profileIds()));
    }

    @PutMapping("/{id}/parish-role")
    @PreAuthorize("hasRole('HOMELANDER')")
    ResponseEntity<ManageUsers.UserOutput> changeParishRole(@AuthenticationPrincipal CustomUserDetails actor,
            @PathVariable UUID id, @Valid @RequestBody ParishRoleRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(users.changeParishRole(UserId.generate(id), request.parishRole(), actor.accessActor()));
    }

    @PutMapping("/{id}/password")
    ResponseEntity<Void> resetPassword(@AuthenticationPrincipal CustomUserDetails actor, @PathVariable UUID id,
            @Valid @RequestBody ResetPasswordRequest request) {
        users.resetPassword(UserId.generate(id), request.password(), actor.accessActor());
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(ManageUsers.InvalidPasswordException.class)
    ResponseEntity<Void> invalidPassword() {
        return ResponseEntity.badRequest().build();
    }

    @ExceptionHandler(ManageUsers.UserNotFoundException.class)
    ResponseEntity<Void> userNotFound() {
        return ResponseEntity.notFound().build();
    }

    @ExceptionHandler(UsernameAlreadyExistsException.class)
    ResponseEntity<Void> duplicateUsername() {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    record ResetPasswordRequest(@NotBlank String password) {}
    record ParishRoleRequest(@NotNull ParishRole parishRole) {}
    record UserProfilesRequest(@NotNull Set<@NotNull UUID> profileIds) {}
}

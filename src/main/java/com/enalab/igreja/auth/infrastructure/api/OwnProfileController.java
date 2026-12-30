package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.ManageUsers;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth/me/profile")
class OwnProfileController {
    private final ManageUsers users;

    @GetMapping
    ResponseEntity<ManageUsers.OwnProfile> profile(@AuthenticationPrincipal CustomUserDetails user) {
        return response(users.ownProfile(UserId.generate(user.id())));
    }

    @PatchMapping
    ResponseEntity<ManageUsers.OwnProfile> rename(@AuthenticationPrincipal CustomUserDetails user,
            @Valid @RequestBody DisplayName input) {
        return response(users.updateOwnName(UserId.generate(user.id()), input.name()));
    }

    private ResponseEntity<ManageUsers.OwnProfile> response(ManageUsers.OwnProfile details) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(details);
    }

    @ExceptionHandler(ManageUsers.UserNotFoundException.class)
    ResponseEntity<Void> missing() {
        return ResponseEntity.notFound().build();
    }

    record DisplayName(@NotBlank @Size(max = 255) String name) {}
}

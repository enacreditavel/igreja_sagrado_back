package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.ManageOwnProfile;
import com.enalab.igreja.auth.application.OwnProfileProblem;
import com.enalab.igreja.auth.application.RegistrationProblem;
import com.enalab.igreja.auth.domain.BrazilianAddress;
import com.enalab.igreja.auth.domain.RegistrationChannel;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/auth/me/profile")
class OwnProfileController {
    private final ManageOwnProfile profiles;

    @GetMapping
    ResponseEntity<ManageOwnProfile.ProfileView> profile(@AuthenticationPrincipal CustomUserDetails user) {
        return response(profiles.profile(user.id()));
    }

    @PatchMapping
    ResponseEntity<ManageOwnProfile.ProfileView> update(@AuthenticationPrincipal CustomUserDetails user,
            @Valid @RequestBody ProfileUpdate input) {
        return response(profiles.update(user.id(), user.passwordVersion(), input.name(), input.address()));
    }

    @PutMapping("/password")
    ResponseEntity<Void> password(@AuthenticationPrincipal CustomUserDetails user,
            @Valid @RequestBody PasswordUpdate input, HttpServletRequest request) {
        profiles.changePassword(user.id(), user.passwordVersion(), input.currentPassword(), input.newPassword(),
                request.getRemoteAddr());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/contact-changes")
    ResponseEntity<ManageOwnProfile.Challenge> start(@AuthenticationPrincipal CustomUserDetails user,
            @Valid @RequestBody ContactInput input, HttpServletRequest request) {
        var challenge = profiles.start(user.id(), user.passwordVersion(), input.channel(), input.destination(),
                input.currentPassword(), request.getRemoteAddr());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(challenge);
    }

    @PostMapping("/contact-changes/{id}/resend")
    ResponseEntity<ManageOwnProfile.Challenge> resend(@AuthenticationPrincipal CustomUserDetails user,
            @PathVariable UUID id, HttpServletRequest request) {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore())
                .body(profiles.resend(user.id(), user.passwordVersion(), id, request.getRemoteAddr()));
    }

    @PostMapping("/contact-changes/{id}/confirm")
    ResponseEntity<ManageOwnProfile.ProfileView> confirm(@AuthenticationPrincipal CustomUserDetails user,
            @PathVariable UUID id, @RequestBody CodeInput input, HttpServletRequest request) {
        String code = input.code() != null && input.code().isString() ? input.code().asText() : null;
        return response(profiles.confirm(user.id(), user.passwordVersion(), id, code, request.getRemoteAddr()));
    }

    private ResponseEntity<ManageOwnProfile.ProfileView> response(ManageOwnProfile.ProfileView details) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(details);
    }

    @ExceptionHandler(OwnProfileProblem.class)
    ResponseEntity<ErrorBody> error(OwnProfileProblem problem) {
        var status = switch (problem.code()) {
            case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
            case INVALID_CREDENTIALS -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONTACT_UNAVAILABLE, VERIFICATION_INVALID -> HttpStatus.CONFLICT;
            case VERIFICATION_EXPIRED -> HttpStatus.GONE;
            case LIMIT_REACHED -> HttpStatus.TOO_MANY_REQUESTS;
            case DELIVERY_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(new ErrorBody(problem.code().name()));
    }

    @ExceptionHandler({RegistrationProblem.class, MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ErrorBody> invalid() {
        return error(new OwnProfileProblem(OwnProfileProblem.Code.INVALID_INPUT));
    }

    record ProfileUpdate(@Size(max = 255) String name, BrazilianAddress address) {}
    record PasswordUpdate(@NotBlank @Size(max = 72) String currentPassword,
                          @NotBlank @Size(max = 72) String newPassword) {}
    record ContactInput(@NotNull RegistrationChannel channel, @NotBlank @Size(max = 255) String destination,
                        @NotBlank @Size(max = 72) String currentPassword) {}
    record CodeInput(JsonNode code) {}
    record ErrorBody(String code) {}
}

package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.FirstLoginVerification;
import com.enalab.igreja.auth.application.ManageMemberships;
import com.enalab.igreja.auth.domain.Membership;
import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
class AuthController {
    private final AuthenticationManager authenticationManager;
    private final FirstLoginVerification verification;
    private final VerificationResponses responses;
    private final ManageMemberships memberships;

    @PostMapping("/login")
    ResponseEntity<?> login(@RequestBody LoginRequest request) {
        if (request.username() == null || request.username().isBlank() || request.username().length() > 255
                || request.password() == null || request.password().isBlank()
                || request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            return ResponseEntity.badRequest().build();
        }
        try {
            var credentials = UsernamePasswordAuthenticationToken.unauthenticated(
                    request.username(), request.password());
            var result = authenticationManager.authenticate(credentials);
            var principal = (CustomUserDetails) result.getPrincipal();
            var decision = verification.prepare(principal.id(), principal.passwordVersion());
            if (decision.confirmation() != null) {
                return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(decision.confirmation());
            }
            return responses.authenticated(CustomUserDetails.from(decision.authenticated()));
        } catch (AuthenticationException ex) {
            return ResponseEntity.status(401).build();
        }
    }

    @GetMapping("/me")
    ResponseEntity<CurrentUserResponse> me(@AuthenticationPrincipal CustomUserDetails user) {
        var actor = user.accessActor();
        var capabilities = new ArrayList<String>();
        if (actor.managesAccounts()) {
            capabilities.addAll(List.of("MANAGE_USERS", "MANAGE_PROFILES", "MANAGE_ORGANIZATIONS",
                    "APPROVE_ANY_MEMBERSHIP", "ASSIGN_COORDINATORS"));
        }
        if (actor.parishRole() == ParishRole.SUPERUSER) {
            capabilities.addAll(List.of("ASSIGN_ADMIN", "MANAGE_ORGANIZATION_CATALOG", "DELETE_USERS"));
        }
        var response = new CurrentUserResponse(user.id(), user.getUsername(), user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).toList(), actor.parishRole(), memberships.listOwn(user.id()),
                List.copyOf(capabilities));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(response);
    }

    record LoginRequest(String username, String password) {}
    record CurrentUserResponse(UUID id, String username, List<String> authorities, ParishRole parishRole,
                               List<Membership> memberships, List<String> capabilities) {}
}

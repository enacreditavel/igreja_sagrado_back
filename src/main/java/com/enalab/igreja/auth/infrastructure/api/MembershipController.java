package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.ManageMemberships;
import com.enalab.igreja.auth.domain.Membership;
import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class MembershipController {
    private final ManageMemberships memberships;

    @GetMapping("/organizations")
    ResponseEntity<List<Organization>> organizations() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(memberships.listOrganizations());
    }

    @PostMapping("/organizations")
    ResponseEntity<Organization> createOrganization(@AuthenticationPrincipal CustomUserDetails user,
            @Valid @RequestBody CreateOrganization request) {
        var organization = memberships.createOrganization(request.name(), request.type(), request.movementId(),
                user.accessActor());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(organization);
    }

    @GetMapping("/membership-requests")
    ResponseEntity<List<Membership>> requests(@AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(required = false) UUID organizationId,
            @RequestParam(required = false) Membership.Status status) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.list(user.accessActor(), organizationId, status));
    }

    @GetMapping("/membership-requests/{id}")
    ResponseEntity<Membership> request(@AuthenticationPrincipal CustomUserDetails user, @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(memberships.get(id, user.accessActor()));
    }

    @PostMapping("/membership-requests")
    ResponseEntity<Membership> requestMembership(@AuthenticationPrincipal CustomUserDetails user,
            @Valid @RequestBody RequestMembership request) {
        var membership = memberships.requestForSelf(request.organizationId(), user.accessActor());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(membership);
    }

    @PutMapping("/membership-requests/{id}/approval")
    ResponseEntity<Membership> approve(@AuthenticationPrincipal CustomUserDetails user, @PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(memberships.approve(id, user.accessActor()));
    }

    @PutMapping("/membership-requests/{id}/role")
    ResponseEntity<Membership> changeRole(@AuthenticationPrincipal CustomUserDetails user, @PathVariable UUID id,
            @Valid @RequestBody ChangeRole request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(memberships.changeRole(id, request.role(), user.accessActor()));
    }

    @GetMapping("/membership-notifications")
    ResponseEntity<List<NotificationResponse>> notifications(@AuthenticationPrincipal CustomUserDetails user) {
        var notifications = memberships.notifications(user.accessActor()).stream()
                .map(notice -> new NotificationResponse(notice.id(), "MEMBERSHIP_REQUESTED", notice.createdAt(),
                        notice.membership()))
                .toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(notifications);
    }

    record CreateOrganization(@NotBlank @Size(max = 255) String name, @NotNull Organization.Type type, UUID movementId) {}
    record RequestMembership(@NotNull UUID organizationId) {}
    record ChangeRole(@NotNull Membership.Role role) {}
    record NotificationResponse(UUID id, String type, Instant createdAt, Membership membership) {}
}

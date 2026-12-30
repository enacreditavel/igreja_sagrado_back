package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.ManageOrganizationCatalog;
import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/manage")
@PreAuthorize("hasRole('HOMELANDER')")
@RequiredArgsConstructor
class OrganizationCatalogController {
    private final ManageOrganizationCatalog catalog;

    @GetMapping
    ResponseEntity<List<Organization>> list(@RequestParam(required = false) Organization.Type type,
            @RequestParam(required = false) Boolean active, @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(catalog.list(type, active, user.accessActor()));
    }

    @PutMapping("/{id}")
    ResponseEntity<Organization> edit(@PathVariable UUID id, @Valid @RequestBody EditOrganization request,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(catalog.edit(id, request.name(), request.movementId(), user.accessActor()));
    }

    @PutMapping("/{id}/state")
    ResponseEntity<Organization> changeState(@PathVariable UUID id, @Valid @RequestBody ChangeState request,
            @AuthenticationPrincipal CustomUserDetails user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(catalog.changeState(id, request.active(), user.accessActor()));
    }

    record EditOrganization(@NotBlank @Size(max = 255) String name, UUID movementId) {}
    record ChangeState(@NotNull Boolean active) {}
}

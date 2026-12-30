package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.AccountRegistration;
import com.enalab.igreja.auth.application.ManageMemberships;
import com.enalab.igreja.auth.application.RegistrationLimits;
import com.enalab.igreja.auth.application.RegistrationProblem;
import com.enalab.igreja.auth.domain.Organization;
import com.enalab.igreja.auth.domain.UsernameAlreadyExistsException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth/registration")
@RequiredArgsConstructor
class PublicRegistrationController {
    private final AccountRegistration registration;
    private final ManageMemberships memberships;
    private final RegistrationLimits limits;

    @GetMapping("/options")
    ResponseEntity<RegistrationOptions> options() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new RegistrationOptions(registration.profileDetailsRequired()));
    }

    @GetMapping("/organizations")
    ResponseEntity<List<PublicOrganization>> organizations() {
        var catalog = memberships.listOrganizations().stream()
                .map(org -> new PublicOrganization(org.id(), org.name(), org.type())).toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(catalog);
    }

    @PostMapping
    ResponseEntity<?> register(@Valid @RequestBody AccountRegistrationRequest request, HttpServletRequest servlet) {
        if (!limits.consumeOrigin("signup", servlet.getRemoteAddr(), 10)) {
            return failure(HttpStatus.TOO_MANY_REQUESTS, "LIMIT_REACHED");
        }
        try {
            registration.create(request.toInput(), true);
            return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                    .body(new State("ACCOUNT_CREATED"));
        } catch (UsernameAlreadyExistsException ex) {
            return failure(HttpStatus.CONFLICT, "REGISTRATION_UNAVAILABLE");
        }
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            RegistrationProblem.class})
    ResponseEntity<ErrorResponse> invalidInput() {
        return failure(HttpStatus.BAD_REQUEST, "INVALID_INPUT");
    }

    private ResponseEntity<ErrorResponse> failure(HttpStatus status, String code) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(new ErrorResponse(code));
    }

    record PublicOrganization(UUID id, String name, Organization.Type type) {}
    record RegistrationOptions(boolean profileDetailsRequired) {}
    record State(String state) {}
    record ErrorResponse(String code) {}
}

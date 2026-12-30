package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.ManageProfiles;
import com.enalab.igreja.auth.application.MembershipAccessException;
import com.enalab.igreja.auth.application.RegistrationProblem;
import com.enalab.igreja.auth.domain.DuplicateMembershipDataException;
import com.enalab.igreja.auth.domain.ProfileNameAlreadyExistsException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {ProfileController.class, UserController.class, MembershipController.class, OrganizationCatalogController.class})
class AccessManagementErrors {
    @ExceptionHandler({ManageProfiles.InvalidAccessSelectionException.class, MethodArgumentNotValidException.class, RegistrationProblem.class})
    ResponseEntity<Void> invalidSelection() {
        return ResponseEntity.badRequest().build();
    }

    @ExceptionHandler(ManageProfiles.ResourceNotFoundException.class)
    ResponseEntity<Void> resourceNotFound() {
        return ResponseEntity.notFound().build();
    }

    @ExceptionHandler(MembershipAccessException.class)
    ResponseEntity<Void> membershipError(MembershipAccessException exception) {
        var status = switch (exception.getKind()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case CONFLICT -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).build();
    }

    @ExceptionHandler({ProfileNameAlreadyExistsException.class, DuplicateMembershipDataException.class})
    ResponseEntity<Void> duplicateProfile() {
        return ResponseEntity.status(HttpStatus.CONFLICT).build();
    }
}

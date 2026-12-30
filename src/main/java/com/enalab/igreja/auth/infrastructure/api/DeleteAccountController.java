package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.DeleteAccount;
import com.enalab.igreja.auth.application.DeleteAccountProblem;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasRole('HOMELANDER')")
@RequiredArgsConstructor
class DeleteAccountController {
    private final DeleteAccount deleteAccount;

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal CustomUserDetails actor, @PathVariable UUID id,
            @Valid @RequestBody Confirmation confirmation, HttpServletRequest servlet) {
        if (confirmation.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new DeleteAccountProblem(DeleteAccountProblem.Code.INVALID_INPUT);
        }
        deleteAccount.execute(actor.accessActor(), id, confirmation.username(), confirmation.password(),
                servlet.getRemoteAddr());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    ResponseEntity<ErrorResponse> invalid() {
        return error(new DeleteAccountProblem(DeleteAccountProblem.Code.INVALID_INPUT));
    }

    @ExceptionHandler(DeleteAccountProblem.class)
    ResponseEntity<ErrorResponse> error(DeleteAccountProblem problem) {
        var status = switch (problem.getCode()) {
            case INVALID_INPUT, USERNAME_MISMATCH -> HttpStatus.BAD_REQUEST;
            case CONFIRMATION_FAILED -> HttpStatus.FORBIDDEN;
            case USER_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case SELF_DELETION, PROTECTED_ACCOUNT -> HttpStatus.CONFLICT;
            case LIMIT_REACHED -> HttpStatus.TOO_MANY_REQUESTS;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ErrorResponse(problem.getCode()));
    }

    record Confirmation(@NotBlank @Size(max = 255) String username,
                        @NotBlank @Size(max = 72) String password) {}
    record ErrorResponse(DeleteAccountProblem.Code code) {}
}

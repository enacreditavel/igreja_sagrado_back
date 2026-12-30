package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.FirstLoginProblem;
import com.enalab.igreja.auth.application.FirstLoginVerification;
import com.enalab.igreja.auth.domain.RegistrationChannel;
import com.enalab.igreja.auth.infrastructure.security.CustomUserDetails;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

@RestController
@Profile("!first-login-local")
@RequestMapping("/api/auth/login/verification/{attemptId}")
@RequiredArgsConstructor
class FirstLoginController {
    private final FirstLoginVerification verification;
    private final VerificationResponses responses;

    @PostMapping("/send")
    ResponseEntity<FirstLoginVerification.Challenge> send(@PathVariable UUID attemptId,
            @Valid @RequestBody ChannelRequest request, HttpServletRequest servlet) {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore())
                .body(verification.send(attemptId, request.channel(), false, servlet.getRemoteAddr()));
    }

    @PostMapping("/resend")
    ResponseEntity<FirstLoginVerification.Challenge> resend(@PathVariable UUID attemptId, HttpServletRequest servlet) {
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore())
                .body(verification.send(attemptId, null, true, servlet.getRemoteAddr()));
    }

    @PostMapping("/verify")
    ResponseEntity<VerificationResponses.Token> verify(@PathVariable UUID attemptId,
            @RequestBody CodeRequest request, HttpServletRequest servlet) {
        var value = request.code();
        if (value == null || !value.isString() || !value.asText().matches("[0-9]{6}")) {
            throw new FirstLoginProblem(FirstLoginProblem.Code.INVALID_INPUT);
        }
        return responses.authenticated(CustomUserDetails.from(
                verification.confirm(attemptId, value.asText(), servlet.getRemoteAddr())));
    }

    record ChannelRequest(@NotNull RegistrationChannel channel) {}
    record CodeRequest(JsonNode code) {}
}

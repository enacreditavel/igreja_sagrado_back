package com.enalab.igreja.auth.domain;

import lombok.Builder;

import java.time.Instant;
import java.util.UUID;

@Builder(toBuilder = true)
public record LoginAttempt(UUID id, UUID userId, long passwordVersion, Instant validUntil, RegistrationChannel channel,
                           String destination, String codeHash, String verificationSid, Instant smsExpiresAt, Instant codeExpiresAt,
                           Instant resendAvailableAt, int sends, int attempts, Instant completedAt) {
    public LoginAttempt close(Instant now) {
        return toBuilder().completedAt(now).destination(null).codeHash(null).verificationSid(null).build();
    }
}

package com.enalab.igreja.auth.domain;

import lombok.Builder;
import java.time.Instant;
import java.util.UUID;

@Builder(toBuilder = true)
public record ContactChange(UUID id, UUID userId, RegistrationChannel channel, long passwordVersion,
                            String destination, String codeHash, String verificationSid, Instant expiresAt,
                            Instant resendAt, int attempts, int sends) {}

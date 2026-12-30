package com.enalab.igreja.auth.domain;

import java.time.Instant;

public interface RegistrationRepository {
    int incrementLimit(String bucket, Instant expiresAt);
    void purgeExpired(Instant now);
}

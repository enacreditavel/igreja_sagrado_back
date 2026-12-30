package com.enalab.igreja.auth.infrastructure.security;

import com.enalab.igreja.auth.domain.AccountVerificationRepository;
import com.enalab.igreja.auth.domain.RegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Component
@EnableScheduling
@ConditionalOnWebApplication
@RequiredArgsConstructor
class RegistrationCleanup {
    private final RegistrationRepository registrations;
    private final AccountVerificationRepository verifications;

    @Scheduled(initialDelay = 900_000, fixedDelay = 900_000)
    @Transactional
    public void purge() {
        Instant now = Instant.now();
        verifications.purgeExpired(now);
        registrations.purgeExpired(now);
    }
}

package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.RegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class RegistrationLimits {
    private static final long WINDOW = 3600;
    private final RegistrationRepository registrations;
    private final RegistrationProtection protection;

    @Transactional
    public boolean consumeOrigin(String operation, String address, int maximum) {
        return consumeFor(operation + ":origin:" + protection.originKey(address), maximum);
    }

    @Transactional
    public boolean consumeFor(String scope, int maximum) {
        long window = Instant.now().getEpochSecond() / WINDOW;
        String key = protection.rateDigest("limit:" + scope + ":" + window);
        return registrations.incrementLimit(key, Instant.ofEpochSecond((window + 1) * WINDOW)) <= maximum;
    }
}

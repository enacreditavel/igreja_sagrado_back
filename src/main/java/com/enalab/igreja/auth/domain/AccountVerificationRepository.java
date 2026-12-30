package com.enalab.igreja.auth.domain;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface AccountVerificationRepository {
    Optional<LoginAttempt> findByUser(UUID userId);
    Optional<UUID> findUserByAttempt(UUID attemptId);
    void saveAttempt(LoginAttempt attempt);
    boolean reserveDestination(String key, UUID attemptId, Instant now, Instant validUntil);
    boolean hasVerifiedContact(UUID userId, String email, String phone);
    boolean isContactClaimed(RegistrationChannel channel, String destination);
    void verifyContact(UUID userId, RegistrationChannel channel, String destination, Instant now);
    void saveAddress(UUID userId, BrazilianAddress address);
    Optional<BrazilianAddress> findAddress(UUID userId);
    void replaceAddress(UUID userId, BrazilianAddress address);
    Optional<ContactChange> findContactChange(UUID userId, UUID changeId);
    void saveContactChange(ContactChange change);
    void deleteContactChange(UUID userId, RegistrationChannel channel);
    void replaceVerifiedContact(UUID userId, RegistrationChannel channel, String destination, Instant now);
    void deferOrganizations(UUID userId, Set<UUID> organizationIds);
    Set<UUID> takeDeferredOrganizations(UUID userId);
    void removePersonalData(UUID userId);
    void purgeExpired(Instant now);
}

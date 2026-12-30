package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static com.enalab.igreja.auth.application.FirstLoginProblem.Code.*;

@Service
public class FirstLoginVerification {
    private static final Duration LIFETIME = Duration.ofMinutes(30);
    private static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
    private static final Duration RESEND_WAIT = Duration.ofMinutes(1);
    private static final int MAX_SENDS = 4;
    private static final int MAX_ATTEMPTS = 5;

    private final AccountVerificationRepository store;
    private final UserRepository users;
    private final ManageMemberships memberships;
    private final RegistrationProtection protection;
    private final RegistrationDelivery delivery;
    private final RegistrationLimits limits;
    private final boolean localTest;
    private final TransactionTemplate transaction;

    FirstLoginVerification(AccountVerificationRepository store, UserRepository users, ManageMemberships memberships,
            RegistrationProtection protection, RegistrationDelivery delivery, RegistrationLimits limits,
            PlatformTransactionManager manager, Environment environment) {
        this.store = store;
        this.users = users;
        this.memberships = memberships;
        this.protection = protection;
        this.delivery = delivery;
        this.limits = limits;
        this.localTest = environment.matchesProfiles("first-login-local");
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public LoginDecision prepare(UUID userId, long passwordVersion) {
        return transaction.execute(tx -> {
            var account = activeUser(userId);
            if (account.getPasswordVersion() != passwordVersion) {
                throw new FirstLoginProblem(VERIFICATION_UNAVAILABLE);
            }
            if (localTest) {
                memberships.requestPreviouslySelected(userId, store.takeDeferredOrganizations(userId));
                return new LoginDecision(account, null);
            }
            if (store.hasVerifiedContact(userId, canonicalEmail(account),
                    address(account, RegistrationChannel.SMS))) {
                return new LoginDecision(account, null);
            }
            var channels = availableChannels(account);
            if (channels.isEmpty()) {
                throw new FirstLoginProblem(NO_VERIFICATION_CHANNEL);
            }
            var now = Instant.now();
            var attempt = store.findByUser(userId)
                    .filter(candidate -> candidate.passwordVersion() == passwordVersion
                            && candidate.completedAt() == null && now.isBefore(candidate.validUntil()))
                    .orElseGet(() -> {
                        var opened = LoginAttempt.builder().id(UUID.randomUUID()).userId(userId)
                                .passwordVersion(passwordVersion).validUntil(now.plus(LIFETIME)).build();
                        store.saveAttempt(opened);
                        return opened;
                    });
            return new LoginDecision(null, new Required("VERIFICATION_REQUIRED", attempt.id(), attempt.validUntil(),
                    channels));
        });
    }

    public Challenge send(UUID attemptId, RegistrationChannel channel, boolean resend, String remoteAddress) {
        limit("login-send:origin:" + protection.originKey(remoteAddress), 20);
        UUID owner = owner(attemptId);
        limit("login-send:account:" + owner, 10);
        return transaction.execute(tx -> {
            var account = activeUser(owner);
            var attempt = open(attemptId, account);
            var chosen = resend ? attempt.channel() : channel;
            if (chosen == null || (resend && attempt.channel() == null)) {
                throw new FirstLoginProblem(INVALID_INPUT);
            }
            if (!resend && chosen == attempt.channel()) {
                throw new FirstLoginProblem(LIMIT_REACHED);
            }

            String destination = address(account, chosen);
            if (!protection.available() || destination == null || !delivery.isAvailable(chosen)) {
                throw new FirstLoginProblem(DELIVERY_UNAVAILABLE);
            }
            var now = Instant.now();
            if (attempt.attempts() >= MAX_ATTEMPTS) {
                throw new FirstLoginProblem(LIMIT_REACHED);
            }
            enforceSendLimits(attempt, chosen, destination, now);
            return issue(attempt, chosen, destination, now);
        });
    }

    public User confirm(UUID attemptId, String code, String remoteAddress) {
        limit("login-verify:origin:" + protection.originKey(remoteAddress), 40);
        UUID owner = owner(attemptId);
        limit("login-verify:account:" + owner, 15);
        Completion completion;
        try {
            completion = transaction.execute(tx -> verify(attemptId, owner, code));
        } catch (RegistrationContactConflictException ex) {
            throw new FirstLoginProblem(VERIFICATION_UNAVAILABLE);
        }
        if (completion.error() != null) {
            throw new FirstLoginProblem(completion.error());
        }
        return completion.account();
    }

    private Completion verify(UUID id, UUID owner, String code) {
        var account = activeUser(owner);
        var attempt = open(id, account);
        var now = Instant.now();
        if (attempt.channel() == null) {
            throw new FirstLoginProblem(INVALID_INPUT);
        }
        if (!now.isBefore(attempt.codeExpiresAt())) {
            throw new FirstLoginProblem(VERIFICATION_EXPIRED);
        }
        if (attempt.attempts() >= MAX_ATTEMPTS) {
            throw new FirstLoginProblem(LIMIT_REACHED);
        }
        if (!protection.available() || !Objects.equals(attempt.destination(), address(account, attempt.channel()))) {
            throw new FirstLoginProblem(VERIFICATION_UNAVAILABLE);
        }
        var counted = attempt.toBuilder().attempts(attempt.attempts() + 1).build();
        RegistrationDelivery.Verification result;
        try {
            result = attempt.channel() == RegistrationChannel.EMAIL
                    ? protection.matches(id, code, attempt.codeHash())
                        ? RegistrationDelivery.Verification.APPROVED : RegistrationDelivery.Verification.INVALID
                    : delivery.verifySms(attempt.verificationSid(), attempt.destination(), code);
        } catch (RegistrationDeliveryUnavailableException ex) {
            store.saveAttempt(counted);
            return Completion.failure(DELIVERY_UNAVAILABLE);
        }
        if (result != RegistrationDelivery.Verification.APPROVED) {
            store.saveAttempt(counted);
            return Completion.failure(switch (result) {
                case EXPIRED -> VERIFICATION_EXPIRED;
                case LIMITED -> LIMIT_REACHED;
                default -> INVALID_CODE;
            });
        }
        if (store.isContactClaimed(attempt.channel(), attempt.destination())) {
            store.saveAttempt(counted.toBuilder().channel(null).destination(null).codeHash(null)
                    .verificationSid(null).codeExpiresAt(null).build());
            return Completion.failure(VERIFICATION_UNAVAILABLE);
        }
        store.verifyContact(owner, attempt.channel(), attempt.destination(), now);
        memberships.requestPreviouslySelected(owner, store.takeDeferredOrganizations(owner));
        store.saveAttempt(counted.close(now));
        return new Completion(account, null);
    }

    private void enforceSendLimits(LoginAttempt attempt, RegistrationChannel channel, String destination, Instant now) {
        if (attempt.sends() >= MAX_SENDS
                || (attempt.resendAvailableAt() != null && now.isBefore(attempt.resendAvailableAt()))) {
            throw new FirstLoginProblem(LIMIT_REACHED);
        }
        String key = protection.digest("destination:" + channel + ":" + destination);
        if (!store.reserveDestination(key, attempt.id(), now, attempt.validUntil())) {
            throw new FirstLoginProblem(LIMIT_REACHED);
        }
    }

    private Challenge issue(LoginAttempt attempt, RegistrationChannel channel, String destination, Instant now) {
        var expiration = now.plus(CODE_LIFETIME);
        var update = attempt.toBuilder().channel(channel).destination(destination)
                .sends(attempt.sends() + 1).resendAvailableAt(now.plus(RESEND_WAIT));
        try {
            if (channel == RegistrationChannel.EMAIL) {
                String code = protection.newCode();
                while (protection.matches(attempt.id(), code, attempt.codeHash())) {
                    code = protection.newCode();
                }
                delivery.sendEmail(destination, code);
                update.codeHash(protection.codeHash(attempt.id(), code));
            } else {
                String sid = delivery.sendSms(destination);
                if (sid.equals(attempt.verificationSid()) && attempt.smsExpiresAt() != null) {
                    expiration = attempt.smsExpiresAt();
                }
                update.verificationSid(sid).smsExpiresAt(expiration);
            }
        } catch (RegistrationDeliveryLimitException ex) {
            throw new FirstLoginProblem(LIMIT_REACHED);
        } catch (RegistrationDeliveryUnavailableException ex) {
            throw new FirstLoginProblem(DELIVERY_UNAVAILABLE);
        }
        var saved = update.codeExpiresAt(expiration.isBefore(attempt.validUntil()) ? expiration : attempt.validUntil())
                .build();
        store.saveAttempt(saved);
        return new Challenge(saved.id(), channel, mask(channel, destination), saved.codeExpiresAt(),
                saved.resendAvailableAt());
    }

    private LoginAttempt open(UUID id, User user) {
        var attempt = store.findByUser(user.getUserId().id()).filter(value -> value.id().equals(id))
                .orElseThrow(() -> new FirstLoginProblem(VERIFICATION_NOT_FOUND));
        if (attempt.completedAt() != null || attempt.passwordVersion() != user.getPasswordVersion()
                || store.hasVerifiedContact(user.getUserId().id(), canonicalEmail(user),
                        address(user, RegistrationChannel.SMS))) {
            throw new FirstLoginProblem(VERIFICATION_UNAVAILABLE);
        }
        if (!Instant.now().isBefore(attempt.validUntil())) {
            throw new FirstLoginProblem(VERIFICATION_EXPIRED);
        }
        return attempt;
    }

    private User activeUser(UUID id) {
        return users.findForProfileUpdate(UserId.generate(id))
                .orElseThrow(() -> new FirstLoginProblem(VERIFICATION_NOT_FOUND));
    }

    private UUID owner(UUID id) {
        return store.findUserByAttempt(id).orElseThrow(() -> new FirstLoginProblem(VERIFICATION_NOT_FOUND));
    }

    private void limit(String scope, int maximum) {
        if (!limits.consumeFor(scope, maximum)) {
            throw new FirstLoginProblem(LIMIT_REACHED);
        }
    }

    private List<ChannelOption> availableChannels(User account) {
        if (!protection.available()) {
            return List.of();
        }
        var channels = new ArrayList<ChannelOption>();
        for (var channel : RegistrationChannel.values()) {
            String destination = address(account, channel);
            if (destination != null && delivery.isAvailable(channel)) {
                channels.add(new ChannelOption(channel, mask(channel, destination)));
            }
        }
        return List.copyOf(channels);
    }

    private String canonicalEmail(User user) {
        return user.getEmail() == null ? null : user.getEmail().strip().toLowerCase(java.util.Locale.ROOT);
    }

    private String address(User user, RegistrationChannel channel) {
        return channel == RegistrationChannel.EMAIL ? AccountRegistration.normalizeEmail(user.getEmail())
                : AccountRegistration.normalizePhone(user.getPhone());
    }

    private String mask(RegistrationChannel channel, String value) {
        if (channel == RegistrationChannel.SMS) {
            return "+55 •••••••" + value.substring(value.length() - 4);
        }
        int at = value.lastIndexOf('@');
        return value.charAt(0) + "***@" + value.charAt(at + 1) + "***";
    }

    public record LoginDecision(User authenticated, Required confirmation) {}
    public record ChannelOption(RegistrationChannel channel, String maskedDestination) {}
    public record Required(String state, UUID attemptId, Instant expiresAt, List<ChannelOption> channels) {}
    public record Challenge(UUID attemptId, RegistrationChannel channel, String maskedDestination, Instant expiresAt,
                            Instant resendAvailableAt) {}

    private record Completion(User account, FirstLoginProblem.Code error) {
        private static Completion failure(FirstLoginProblem.Code error) {
            return new Completion(null, error);
        }
    }
}

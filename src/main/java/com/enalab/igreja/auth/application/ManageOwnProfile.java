package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.enalab.igreja.auth.application.OwnProfileProblem.Code.*;

@Service
public class ManageOwnProfile {
    private final UserRepository users;
    private final AccountVerificationRepository store;
    private final RegistrationProtection protection;
    private final RegistrationDelivery delivery;
    private final RegistrationLimits limits;
    private final PasswordEncoder passwords;
    private final TransactionTemplate transaction;

    ManageOwnProfile(UserRepository users, AccountVerificationRepository store, RegistrationProtection protection,
                     RegistrationDelivery delivery, RegistrationLimits limits, PasswordEncoder passwords,
                     PlatformTransactionManager manager) {
        this.users = users;
        this.store = store;
        this.protection = protection;
        this.delivery = delivery;
        this.limits = limits;
        this.passwords = passwords;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public ProfileView profile(UUID id) {
        return transaction.execute(tx -> view(users.findById(UserId.generate(id))
                .orElseThrow(() -> new OwnProfileProblem(NOT_FOUND))));
    }

    public ProfileView update(UUID id, long version, String name, BrazilianAddress address) {
        if (name == null && address == null || name != null && name.isBlank()) throw new OwnProfileProblem(INVALID_INPUT);
        var normalized = address == null ? null : AccountRegistration.normalizeAddress(address);
        return transaction.execute(tx -> {
            User user = account(id, version);
            if (name != null) user = users.updateName(user.getUserId(), name.strip()).orElseThrow();
            if (normalized == null) return view(user);
            users.updateAddress(user.getUserId(), normalized.display());
            store.replaceAddress(id, normalized);
            return view(users.findById(user.getUserId()).orElseThrow());
        });
    }

    public void changePassword(UUID id, long version, String currentPassword, String newPassword, String origin) {
        rate("reauth", id, origin, 10);
        if (!PasswordPolicy.isValid(newPassword)) throw new OwnProfileProblem(INVALID_INPUT);
        transaction.executeWithoutResult(tx -> {
            var user = account(id, version);
            authenticate(user, currentPassword);
            users.replacePassword(user.getUserId(), passwords.encode(newPassword));
            for (var channel : RegistrationChannel.values()) store.deleteContactChange(id, channel);
        });
    }

    public Challenge start(UUID id, long version, RegistrationChannel channel, String destination,
                           String currentPassword, String origin) {
        rate("reauth", id, origin, 10);
        rate("contact-send", id, origin, 8);
        String normalized = channel == RegistrationChannel.EMAIL ? AccountRegistration.normalizeEmail(destination)
                : AccountRegistration.normalizePhone(destination);
        if (normalized == null) throw new OwnProfileProblem(INVALID_INPUT);
        return transaction.execute(tx -> {
            var user = account(id, version);
            authenticate(user, currentPassword);
            String current = channel == RegistrationChannel.EMAIL ? AccountRegistration.normalizeEmail(user.getEmail())
                    : AccountRegistration.normalizePhone(user.getPhone());
            if (normalized.equals(current)) throw new OwnProfileProblem(INVALID_INPUT);
            if (store.isContactClaimed(channel, normalized)) throw new OwnProfileProblem(CONTACT_UNAVAILABLE);
            var now = Instant.now();
            var change = ContactChange.builder().id(UUID.randomUUID()).userId(id).channel(channel)
                    .passwordVersion(version).destination(normalized).expiresAt(now.plusSeconds(600)).build();
            return send(change, now);
        });
    }

    public Challenge resend(UUID id, long version, UUID changeId, String origin) {
        rate("contact-send", id, origin, 8);
        return transaction.execute(tx -> {
            account(id, version);
            var change = open(id, version, changeId);
            var now = Instant.now();
            if (change.sends() >= 3 || now.isBefore(change.resendAt())) throw new OwnProfileProblem(LIMIT_REACHED);
            return send(change, now);
        });
    }

    public ProfileView confirm(UUID id, long version, UUID changeId, String code, String origin) {
        rate("contact-confirm", id, origin, 20);
        if (code == null || !code.matches("[0-9]{6}")) throw new OwnProfileProblem(INVALID_INPUT);
        try {
            var updated = transaction.execute(tx -> {
                var user = account(id, version);
                var change = open(id, version, changeId);
                if (!verified(change, code)) {
                    store.saveContactChange(change.toBuilder().attempts(change.attempts() + 1).build());
                    return null;
                }
                store.replaceVerifiedContact(id, change.channel(), change.destination(), Instant.now());
                users.updateContact(user.getUserId(), change.channel(), change.destination());
                store.deleteContactChange(id, change.channel());
                return view(users.findById(user.getUserId()).orElseThrow());
            });
            if (updated == null) throw new OwnProfileProblem(VERIFICATION_INVALID);
            return updated;
        } catch (RegistrationContactConflictException exception) {
            throw new OwnProfileProblem(CONTACT_UNAVAILABLE);
        }
    }

    private Challenge send(ContactChange change, Instant now) {
        requireProvider(change.channel());
        String destinationKey = protection.digest("destination:" + change.channel() + ":" + change.destination());
        if (!store.reserveDestination(destinationKey, change.id(), now, change.expiresAt())) {
            throw new OwnProfileProblem(LIMIT_REACHED);
        }
        var next = change.toBuilder().sends(change.sends() + 1).resendAt(now.plusSeconds(60));
        try {
            if (change.channel() == RegistrationChannel.EMAIL) {
                String code;
                do { code = protection.newCode(); } while (protection.matches(change.id(), code, change.codeHash()));
                delivery.sendEmail(change.destination(), code);
                next.codeHash(protection.codeHash(change.id(), code));
            } else {
                next.verificationSid(delivery.sendSms(change.destination()));
            }
        } catch (RegistrationDeliveryLimitException exception) {
            throw new OwnProfileProblem(LIMIT_REACHED);
        } catch (RegistrationDeliveryUnavailableException exception) {
            throw new OwnProfileProblem(DELIVERY_UNAVAILABLE);
        }
        var saved = next.build();
        store.saveContactChange(saved);
        return new Challenge(saved.id(), saved.channel(), saved.expiresAt(), saved.resendAt());
    }

    private boolean verified(ContactChange change, String code) {
        requireProvider(change.channel());
        if (change.channel() == RegistrationChannel.EMAIL) return protection.matches(change.id(), code, change.codeHash());
        try {
            return switch (delivery.verifySms(change.verificationSid(), change.destination(), code)) {
                case APPROVED -> true;
                case INVALID -> false;
                case EXPIRED -> throw new OwnProfileProblem(VERIFICATION_EXPIRED);
                case LIMITED -> throw new OwnProfileProblem(LIMIT_REACHED);
            };
        } catch (RegistrationDeliveryUnavailableException exception) {
            throw new OwnProfileProblem(DELIVERY_UNAVAILABLE);
        }
    }

    private ContactChange open(UUID id, long version, UUID changeId) {
        var change = store.findContactChange(id, changeId).orElseThrow(() -> new OwnProfileProblem(NOT_FOUND));
        if (change.passwordVersion() != version) throw new OwnProfileProblem(NOT_FOUND);
        if (!Instant.now().isBefore(change.expiresAt())) throw new OwnProfileProblem(VERIFICATION_EXPIRED);
        if (change.attempts() >= 5) throw new OwnProfileProblem(LIMIT_REACHED);
        return change;
    }

    private User account(UUID id, long version) {
        var user = users.findForProfileUpdate(UserId.generate(id)).orElseThrow(() -> new OwnProfileProblem(NOT_FOUND));
        if (user.getPasswordVersion() != version) throw new OwnProfileProblem(INVALID_CREDENTIALS);
        return user;
    }

    private void authenticate(User user, String password) {
        if (password == null || password.getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(password, user.getPassword())) throw new OwnProfileProblem(INVALID_CREDENTIALS);
    }

    private void requireProvider(RegistrationChannel channel) {
        if (!protection.available() || !delivery.isAvailable(channel)) throw new OwnProfileProblem(DELIVERY_UNAVAILABLE);
    }

    private void rate(String operation, UUID id, String origin, int maximum) {
        if (!limits.consumeOrigin("profile:" + operation, origin, maximum * 4)
                || !limits.consumeFor("profile:" + operation + ":" + id, maximum)) throw new OwnProfileProblem(LIMIT_REACHED);
    }

    private ProfileView view(User user) {
        return new ProfileView(user.getUsername(), user.getName(), user.getEmail(), user.getPhone(), user.getAddress(),
                store.findAddress(user.getUserId().id()).orElse(null), List.of("name", "address", "email", "phone"));
    }

    public record ProfileView(String username, String name, String email, String phone, String address,
                              BrazilianAddress structuredAddress, List<String> editableFields) {}
    public record Challenge(UUID id, RegistrationChannel channel, Instant expiresAt, Instant resendAvailableAt) {}
}

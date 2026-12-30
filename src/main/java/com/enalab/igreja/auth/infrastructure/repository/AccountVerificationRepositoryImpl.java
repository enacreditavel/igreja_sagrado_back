package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.*;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.nio.ByteBuffer;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
class AccountVerificationRepositoryImpl implements AccountVerificationRepository {
    private final JdbcTemplate sql;
    private final String verificationTable;

    AccountVerificationRepositoryImpl(JdbcTemplate sql, Environment environment) {
        this.sql = sql;
        this.verificationTable = environment.matchesProfiles("first-login-local")
                ? "local_contact_verifications"
                : "account_contact_verifications";
    }

    @Override
    public Optional<LoginAttempt> findByUser(UUID userId) {
        return sql.query("SELECT * FROM first_login_attempts WHERE user_id = ?", this::mapAttempt, id(userId))
                .stream().findFirst();
    }

    @Override
    public Optional<UUID> findUserByAttempt(UUID attemptId) {
        return sql.query("SELECT user_id FROM first_login_attempts WHERE attempt_id = ?",
                (row, index) -> uuid(row.getBytes("user_id")), id(attemptId)).stream().findFirst();
    }

    @Override
    public void saveAttempt(LoginAttempt attempt) {
        sql.update("""
                INSERT INTO first_login_attempts (user_id, attempt_id, password_version, valid_until,
                    channel, destination, code_hash, verification_sid, sms_expires_at, code_expires_at, resend_available_at,
                    sends, attempts, completed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE attempt_id = ?, password_version = ?, valid_until = ?, channel = ?,
                    destination = ?, code_hash = ?, verification_sid = ?, sms_expires_at = ?, code_expires_at = ?,
                    resend_available_at = ?, sends = ?, attempts = ?, completed_at = ?
                """, id(attempt.userId()), id(attempt.id()), attempt.passwordVersion(), time(attempt.validUntil()),
                channel(attempt), attempt.destination(), attempt.codeHash(), attempt.verificationSid(), time(attempt.smsExpiresAt()),
                time(attempt.codeExpiresAt()), time(attempt.resendAvailableAt()), attempt.sends(), attempt.attempts(),
                time(attempt.completedAt()), id(attempt.id()), attempt.passwordVersion(), time(attempt.validUntil()),
                channel(attempt), attempt.destination(), attempt.codeHash(), attempt.verificationSid(), time(attempt.smsExpiresAt()),
                time(attempt.codeExpiresAt()), time(attempt.resendAvailableAt()), attempt.sends(), attempt.attempts(),
                time(attempt.completedAt()));
    }

    @Override
    public boolean reserveDestination(String key, UUID attemptId, Instant now, Instant validUntil) {
        sql.update("""
                INSERT INTO first_login_destinations (destination_key, locked_until)
                VALUES (?, ?) ON DUPLICATE KEY UPDATE destination_key = destination_key
                """, key, time(Instant.EPOCH));
        int changed = sql.update("""
                UPDATE first_login_destinations SET attempt_id = ?, locked_until = ?
                WHERE destination_key = ? AND locked_until <= ?
                """, id(attemptId), time(validUntil), key, time(now));
        return changed == 1 || Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM first_login_destinations WHERE destination_key = ? AND attempt_id = ?)
                """, Boolean.class, key, id(attemptId)));
    }

    @Override
    public boolean hasVerifiedContact(UUID userId, String email, String phone) {
        return Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM %s WHERE user_id = ?
                    AND ((channel = 'EMAIL' AND destination = ?) OR (channel = 'SMS' AND destination = ?)))
                """.formatted(verificationTable), Boolean.class, id(userId), email, phone));
    }

    @Override
    public boolean isContactClaimed(RegistrationChannel channel, String destination) {
        return Boolean.TRUE.equals(sql.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM account_contact_verifications WHERE channel = ? AND destination = ?)
                """, Boolean.class, channel.name(), destination));
    }

    @Override
    public void verifyContact(UUID userId, RegistrationChannel channel, String destination, Instant now) {
        try {
            sql.update("""
                    INSERT INTO %s (user_id, channel, destination, verified_at)
                    VALUES (?, ?, ?, ?)
                    """.formatted(verificationTable), id(userId), channel.name(), destination, time(now));
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraints.isDuplicate(ex)) {
                throw new RegistrationContactConflictException();
            }
            throw ex;
        }
    }

    @Override
    public void saveAddress(UUID userId, BrazilianAddress address) {
        sql.update("""
                INSERT INTO account_addresses (user_id, postal_code, street, house_number, complement,
                    neighborhood, city, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id(userId), address.postalCode(), address.street(), address.number(), address.complement(),
                address.neighborhood(), address.city(), address.state());
    }

    @Override
    public Optional<BrazilianAddress> findAddress(UUID userId) {
        return sql.query("SELECT * FROM account_addresses WHERE user_id = ?", (row, index) ->
                new BrazilianAddress(row.getString("postal_code"), row.getString("street"),
                        row.getString("house_number"), row.getString("complement"), row.getString("neighborhood"),
                        row.getString("city"), row.getString("state")), id(userId)).stream().findFirst();
    }

    @Override
    public void replaceAddress(UUID userId, BrazilianAddress address) {
        sql.update("DELETE FROM account_addresses WHERE user_id = ?", id(userId));
        saveAddress(userId, address);
    }

    @Override
    public Optional<ContactChange> findContactChange(UUID userId, UUID changeId) {
        return sql.query("SELECT * FROM profile_contact_changes WHERE user_id = ? AND id = ?", (row, index) ->
                new ContactChange(changeId, userId, RegistrationChannel.valueOf(row.getString("channel")),
                        row.getLong("password_version"), row.getString("destination"), row.getString("code_hash"),
                        row.getString("verification_sid"), instant(row.getTimestamp("expires_at")),
                        instant(row.getTimestamp("resend_at")), row.getInt("attempts"), row.getInt("sends")),
                id(userId), id(changeId)).stream().findFirst();
    }

    @Override
    public void saveContactChange(ContactChange change) {
        deleteContactChange(change.userId(), change.channel());
        sql.update("""
                INSERT INTO profile_contact_changes (user_id, channel, id, password_version, destination,
                    code_hash, verification_sid, expires_at, resend_at, attempts, sends)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id(change.userId()), change.channel().name(), id(change.id()), change.passwordVersion(),
                change.destination(), change.codeHash(), change.verificationSid(), time(change.expiresAt()),
                time(change.resendAt()), change.attempts(), change.sends());
    }

    @Override
    public void deleteContactChange(UUID userId, RegistrationChannel channel) {
        sql.update("DELETE FROM profile_contact_changes WHERE user_id = ? AND channel = ?", id(userId), channel.name());
    }

    @Override
    public void replaceVerifiedContact(UUID userId, RegistrationChannel channel, String destination, Instant now) {
        sql.update("DELETE FROM account_contact_verifications WHERE user_id = ? AND channel = ?", id(userId), channel.name());
        try {
            sql.update("""
                    INSERT INTO account_contact_verifications (user_id, channel, destination, verified_at)
                    VALUES (?, ?, ?, ?)
                    """, id(userId), channel.name(), destination, time(now));
        } catch (DataIntegrityViolationException ex) {
            if (DatabaseConstraints.isDuplicate(ex)) throw new RegistrationContactConflictException();
            throw ex;
        }
    }

    @Override
    public void deferOrganizations(UUID userId, Set<UUID> organizationIds) {
        var owner = id(userId);
        for (UUID organizationId : organizationIds.stream().sorted().toList()) {
            sql.update("INSERT INTO deferred_organization_requests (user_id, organization_id) VALUES (?, ?)",
                    owner, id(organizationId));
        }
    }

    @Override
    public Set<UUID> takeDeferredOrganizations(UUID userId) {
        var owner = id(userId);
        var ids = sql.query("SELECT organization_id FROM deferred_organization_requests WHERE user_id = ?",
                (row, index) -> uuid(row.getBytes("organization_id")), owner);
        if (!ids.isEmpty()) {
            sql.update("DELETE FROM deferred_organization_requests WHERE user_id = ?", owner);
        }
        return new LinkedHashSet<>(ids);
    }

    @Override
    public void removePersonalData(UUID userId) {
        var owner = id(userId);
        sql.update("DELETE FROM profile_contact_changes WHERE user_id = ?", owner);
        sql.update("DELETE FROM first_login_attempts WHERE user_id = ?", owner);
        sql.update("DELETE FROM deferred_organization_requests WHERE user_id = ?", owner);
        sql.update("DELETE FROM " + verificationTable + " WHERE user_id = ?", owner);
        sql.update("DELETE FROM account_addresses WHERE user_id = ?", owner);
        sql.update("DELETE FROM registration_details WHERE user_id = ?", owner);
        sql.update("""
                DELETE FROM membership_notifications WHERE membership_id IN (
                    SELECT id FROM organization_memberships WHERE user_id = ? AND status = 'PENDING')
                """, owner);
        sql.update("DELETE FROM organization_memberships WHERE user_id = ? AND status = 'PENDING'", owner);
    }

    @Override
    public void purgeExpired(Instant now) {
        sql.update("DELETE FROM profile_contact_changes WHERE expires_at < ?", time(now));
        sql.update("DELETE FROM first_login_attempts WHERE valid_until < ?", time(now));
        sql.update("DELETE FROM first_login_destinations WHERE locked_until < ?", time(now));
    }

    private LoginAttempt mapAttempt(ResultSet row, int index) throws SQLException {
        String channel = row.getString("channel");
        return new LoginAttempt(uuid(row.getBytes("attempt_id")), uuid(row.getBytes("user_id")),
                row.getLong("password_version"), instant(row.getTimestamp("valid_until")),
                channel == null ? null : RegistrationChannel.valueOf(channel), row.getString("destination"),
                row.getString("code_hash"), row.getString("verification_sid"),
                instant(row.getTimestamp("sms_expires_at")), instant(row.getTimestamp("code_expires_at")), instant(row.getTimestamp("resend_available_at")),
                row.getInt("sends"), row.getInt("attempts"), instant(row.getTimestamp("completed_at")));
    }

    private static String channel(LoginAttempt attempt) {
        return attempt.channel() == null ? null : attempt.channel().name();
    }

    private static byte[] id(UUID value) {
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits()).putLong(value.getLeastSignificantBits()).array();
    }

    private static UUID uuid(byte[] bytes) {
        var buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }

    private static Timestamp time(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}

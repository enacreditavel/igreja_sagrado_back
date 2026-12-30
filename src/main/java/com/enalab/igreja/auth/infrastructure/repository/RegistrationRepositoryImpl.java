package com.enalab.igreja.auth.infrastructure.repository;

import com.enalab.igreja.auth.domain.RegistrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;

@Repository
@RequiredArgsConstructor
class RegistrationRepositoryImpl implements RegistrationRepository {
    private final JdbcTemplate sql;

    @Override
    public int incrementLimit(String bucket, Instant expiresAt) {
        sql.update("""
                INSERT INTO registration_limits (bucket_key, expires_at, hits) VALUES (?, ?, 1)
                ON DUPLICATE KEY UPDATE hits = hits + 1
                """, bucket, Timestamp.from(expiresAt));
        return sql.queryForObject("SELECT hits FROM registration_limits WHERE bucket_key = ?", Integer.class, bucket);
    }

    @Override
    public void purgeExpired(Instant now) {
        var cutoff = Timestamp.from(now);
        sql.update("DELETE FROM registration_drafts WHERE valid_until < ?", cutoff);
        sql.update("DELETE FROM registration_destinations WHERE locked_until < ?", cutoff);
        sql.update("DELETE FROM registration_limits WHERE expires_at < ?", cutoff);
    }
}

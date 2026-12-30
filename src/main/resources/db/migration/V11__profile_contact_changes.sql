CREATE TABLE profile_contact_changes (
    user_id BINARY(16) NOT NULL,
    channel VARCHAR(8) NOT NULL,
    id BINARY(16) NOT NULL UNIQUE,
    password_version BIGINT NOT NULL,
    destination VARCHAR(255) NOT NULL,
    code_hash VARCHAR(64),
    verification_sid VARCHAR(34),
    expires_at DATETIME(6) NOT NULL,
    resend_at DATETIME(6) NOT NULL,
    attempts INT NOT NULL,
    sends INT NOT NULL,
    PRIMARY KEY (user_id, channel),
    FOREIGN KEY (user_id) REFERENCES users(id)
);
CREATE INDEX ix_profile_contact_expiration ON profile_contact_changes(expires_at);

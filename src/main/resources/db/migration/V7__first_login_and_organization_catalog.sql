ALTER TABLE organizations ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE TABLE account_addresses (
    user_id BINARY(16) NOT NULL PRIMARY KEY,
    postal_code VARCHAR(8) NOT NULL,
    street VARCHAR(100) NOT NULL,
    house_number VARCHAR(15) NOT NULL,
    complement VARCHAR(80),
    neighborhood VARCHAR(80) NOT NULL,
    city VARCHAR(80) NOT NULL,
    state VARCHAR(2) NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users (id)
);

INSERT INTO account_addresses (user_id, postal_code, street, house_number, complement, neighborhood, city, state)
SELECT user_id, postal_code, street, house_number, complement, neighborhood, city, state FROM registration_details;

CREATE TABLE account_contact_verifications (
    user_id BINARY(16) NOT NULL,
    channel VARCHAR(8) NOT NULL,
    destination VARCHAR(255) NOT NULL,
    verified_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id, channel),
    CONSTRAINT uq_account_verified_destination UNIQUE (channel, destination),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

INSERT INTO account_contact_verifications (user_id, channel, destination, verified_at)
SELECT user_id, verified_channel, verified_contact, verified_at FROM registration_details;

CREATE TABLE deferred_organization_requests (
    user_id BINARY(16) NOT NULL,
    organization_id BINARY(16) NOT NULL,
    PRIMARY KEY (user_id, organization_id),
    FOREIGN KEY (user_id) REFERENCES users (id),
    FOREIGN KEY (organization_id) REFERENCES organizations (id)
);

CREATE TABLE first_login_attempts (
    user_id BINARY(16) NOT NULL PRIMARY KEY,
    attempt_id BINARY(16) NOT NULL UNIQUE,
    password_version BIGINT NOT NULL,
    valid_until DATETIME(6) NOT NULL,
    channel VARCHAR(8),
    destination VARCHAR(255),
    code_hash VARCHAR(64),
    verification_sid VARCHAR(34),
    sms_expires_at DATETIME(6),
    code_expires_at DATETIME(6),
    resend_available_at DATETIME(6),
    sends INTEGER NOT NULL,
    attempts INTEGER NOT NULL,
    completed_at DATETIME(6),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE INDEX ix_first_login_expiration ON first_login_attempts (valid_until);

CREATE TABLE first_login_destinations (
    destination_key VARCHAR(64) NOT NULL PRIMARY KEY,
    attempt_id BINARY(16),
    locked_until DATETIME(6) NOT NULL
);

CREATE INDEX ix_first_login_destination_expiration ON first_login_destinations (locked_until);

INSERT INTO first_login_destinations (destination_key, locked_until)
SELECT destination_key, locked_until FROM registration_destinations WHERE locked_until > CURRENT_TIMESTAMP;
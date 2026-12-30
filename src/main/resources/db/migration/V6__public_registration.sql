CREATE TABLE registration_drafts (
    id BINARY(16) NOT NULL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    username VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL,
    phone VARCHAR(16) NOT NULL,
    postal_code VARCHAR(8) NOT NULL,
    street VARCHAR(100) NOT NULL,
    house_number VARCHAR(15) NOT NULL,
    complement VARCHAR(80),
    neighborhood VARCHAR(80) NOT NULL,
    city VARCHAR(80) NOT NULL,
    state VARCHAR(2) NOT NULL,
    organization_ids VARCHAR(3700) NOT NULL,
    channel VARCHAR(8) NOT NULL,
    destination_key VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255),
    code_hash VARCHAR(64),
    verification_sid VARCHAR(34),
    valid_until DATETIME(6) NOT NULL,
    code_expires_at DATETIME(6) NOT NULL,
    resend_available_at DATETIME(6) NOT NULL,
    sends INTEGER NOT NULL,
    attempts INTEGER NOT NULL,
    completed_at DATETIME(6)
);

CREATE INDEX ix_registration_expiration ON registration_drafts (valid_until);

CREATE TABLE registration_destinations (
    destination_key VARCHAR(64) NOT NULL PRIMARY KEY,
    locked_until DATETIME(6) NOT NULL
);

CREATE INDEX ix_registration_destination_expiration ON registration_destinations (locked_until);

CREATE TABLE registration_limits (
    bucket_key VARCHAR(64) NOT NULL PRIMARY KEY,
    expires_at DATETIME(6) NOT NULL,
    hits INTEGER NOT NULL
);

CREATE INDEX ix_registration_limit_expiration ON registration_limits (expires_at);

CREATE TABLE registration_details (
    user_id BINARY(16) NOT NULL PRIMARY KEY,
    postal_code VARCHAR(8) NOT NULL,
    street VARCHAR(100) NOT NULL,
    house_number VARCHAR(15) NOT NULL,
    complement VARCHAR(80),
    neighborhood VARCHAR(80) NOT NULL,
    city VARCHAR(80) NOT NULL,
    state VARCHAR(2) NOT NULL,
    verified_channel VARCHAR(8) NOT NULL,
    verified_contact VARCHAR(255) NOT NULL,
    verified_at DATETIME(6) NOT NULL,
    CONSTRAINT uq_registration_verified_contact UNIQUE (verified_channel, verified_contact),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

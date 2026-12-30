CREATE TABLE IF NOT EXISTS local_contact_verifications (
    user_id BINARY(16) NOT NULL,
    channel VARCHAR(8) NOT NULL,
    destination VARCHAR(255) NOT NULL,
    verified_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id, channel),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

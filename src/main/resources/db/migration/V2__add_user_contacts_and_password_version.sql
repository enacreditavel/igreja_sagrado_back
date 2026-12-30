ALTER TABLE users ADD (
    phone VARCHAR(32),
    address VARCHAR(500),
    password_version BIGINT NOT NULL DEFAULT 0
);

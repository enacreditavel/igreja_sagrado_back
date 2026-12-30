CREATE TABLE notification_reads (
    user_id BINARY(16) NOT NULL,
    notice_id BINARY(16) NOT NULL,
    read_at DATETIME(6) NOT NULL,
    PRIMARY KEY (user_id, notice_id),
    FOREIGN KEY (user_id) REFERENCES users(id)
);

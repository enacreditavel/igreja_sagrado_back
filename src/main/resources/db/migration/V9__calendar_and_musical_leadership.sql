ALTER TABLE organization_memberships DROP CONSTRAINT ck_membership_state;

UPDATE organization_memberships SET role = 'LEADER' WHERE role = 'COORDINATOR'
  AND organization_id IN (SELECT id FROM organizations WHERE type = 'MUSIC_GROUP');

ALTER TABLE organization_memberships ADD CONSTRAINT ck_membership_state CHECK (
    (status = 'PENDING' AND role IS NULL AND approved_at IS NULL AND approved_by IS NULL)
    OR (status = 'APPROVED' AND role IN ('MEMBER', 'COORDINATOR', 'LEADER')
        AND role IS NOT NULL AND approved_at IS NOT NULL AND approved_by IS NOT NULL)
);

CREATE TABLE calendar_schedule_lock (id INTEGER NOT NULL PRIMARY KEY);
INSERT INTO calendar_schedule_lock (id) VALUES (1);

CREATE TABLE calendar_events (
    id BINARY(16) NOT NULL PRIMARY KEY,
    series_id BINARY(16),
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    status VARCHAR(16) NOT NULL,
    response_deadline DATETIME(6),
    event_data MEDIUMTEXT NOT NULL,
    CONSTRAINT ck_calendar_interval CHECK (starts_at < ends_at)
);
CREATE INDEX ix_calendar_time ON calendar_events (starts_at, ends_at);
CREATE INDEX ix_calendar_series ON calendar_events (series_id, starts_at);
CREATE INDEX ix_calendar_deadline ON calendar_events (status, response_deadline);

CREATE TABLE calendar_notices (
    id BINARY(16) NOT NULL PRIMARY KEY,
    event_id BINARY(16) NOT NULL,
    recipient_id BINARY(16) NOT NULL,
    notice_type VARCHAR(48) NOT NULL,
    detail_key VARCHAR(80) NOT NULL,
    actor_id BINARY(16),
    created_at DATETIME(6) NOT NULL,
    UNIQUE (event_id, recipient_id, notice_type, detail_key),
    FOREIGN KEY (event_id) REFERENCES calendar_events(id)
);
CREATE INDEX ix_calendar_notice_recipient ON calendar_notices (recipient_id, created_at);

CREATE TABLE calendar_history (
    id BINARY(16) NOT NULL PRIMARY KEY,
    event_id BINARY(16) NOT NULL,
    actor_id BINARY(16) NOT NULL,
    action VARCHAR(32) NOT NULL,
    changes TEXT,
    created_at DATETIME(6) NOT NULL,
    FOREIGN KEY (event_id) REFERENCES calendar_events(id)
);
CREATE INDEX ix_calendar_history_event ON calendar_history (event_id, created_at);

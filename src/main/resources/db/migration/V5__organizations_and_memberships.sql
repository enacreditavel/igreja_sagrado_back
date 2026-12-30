CREATE TABLE organizations (
    id BINARY(16) NOT NULL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    type VARCHAR(32) NOT NULL,
    music_ministry_id BINARY(16),
    movement_id BINARY(16),
    CONSTRAINT uq_organization_name_type UNIQUE (type, name),
    FOREIGN KEY (music_ministry_id) REFERENCES organizations (id),
    FOREIGN KEY (movement_id) REFERENCES organizations (id)
);

INSERT INTO organizations (id, name, type) VALUES
    (X'DE3463BE43444B2C9A06C8680A431341', 'Ministério de Liturgia', 'MINISTRY'),
    (X'DE3463BE43444B2C9A06C8680A431342', 'Ministério de Música', 'MINISTRY'),
    (X'DE3463BE43444B2C9A06C8680A431343', 'Ministério da Eucaristia', 'MINISTRY');

CREATE TABLE organization_memberships (
    id BINARY(16) NOT NULL PRIMARY KEY,
    user_id BINARY(16) NOT NULL,
    organization_id BINARY(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    role VARCHAR(16),
    requested_at DATETIME(6) NOT NULL,
    approved_at DATETIME(6),
    approved_by BINARY(16),
    CONSTRAINT uq_membership_user_org UNIQUE (user_id, organization_id),
    CONSTRAINT ck_membership_state CHECK (
        (status = 'PENDING' AND role IS NULL AND approved_at IS NULL AND approved_by IS NULL)
        OR (status = 'APPROVED' AND role IN ('MEMBER', 'COORDINATOR')
            AND role IS NOT NULL AND approved_at IS NOT NULL AND approved_by IS NOT NULL)
    ),
    FOREIGN KEY (user_id) REFERENCES users (id),
    FOREIGN KEY (organization_id) REFERENCES organizations (id),
    FOREIGN KEY (approved_by) REFERENCES users (id)
);

CREATE INDEX ix_membership_org_status_role ON organization_memberships (organization_id, status, role);

CREATE TABLE membership_notifications (
    id BINARY(16) NOT NULL PRIMARY KEY,
    membership_id BINARY(16) NOT NULL UNIQUE,
    created_at DATETIME(6) NOT NULL,
    FOREIGN KEY (membership_id) REFERENCES organization_memberships (id)
);

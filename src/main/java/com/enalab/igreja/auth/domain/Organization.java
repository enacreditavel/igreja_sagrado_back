package com.enalab.igreja.auth.domain;

import java.util.UUID;

public record Organization(UUID id, String name, Type type, UUID musicMinistryId, UUID movementId, boolean active) {
    public static final UUID MUSIC_MINISTRY_ID = UUID.fromString("de3463be-4344-4b2c-9a06-c8680a431342");

    public enum Type { MOVEMENT, MUSIC_GROUP, PASTORAL, MINISTRY }
}

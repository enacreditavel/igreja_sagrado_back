package com.enalab.igreja.auth.domain;


import java.util.UUID;

public record ProfileId(UUID id) {
    public static ProfileId generate(UUID id) {
        return new ProfileId(id);
    }
    public static ProfileId generate(String id) {
        return new ProfileId(UUID.fromString(id));
    }

    public static ProfileId generate() {
        return new ProfileId(UUID.randomUUID());
    }
}

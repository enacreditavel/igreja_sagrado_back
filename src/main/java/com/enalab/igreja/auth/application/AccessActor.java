package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.ParishRole;

import java.util.UUID;

public record AccessActor(UUID id, ParishRole parishRole) {
    public boolean managesAccounts() {
        return parishRole.managesAccounts();
    }
}

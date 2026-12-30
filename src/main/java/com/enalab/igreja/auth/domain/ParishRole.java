package com.enalab.igreja.auth.domain;

public enum ParishRole {
    USER,
    ADMIN,
    SUPERUSER;

    public boolean managesAccounts() {
        return this == ADMIN || this == SUPERUSER;
    }
}

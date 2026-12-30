package com.enalab.igreja.auth.application;

import lombok.Getter;

@Getter
public class MembershipAccessException extends RuntimeException {
    private final Kind kind;

    public MembershipAccessException(Kind kind) {
        this.kind = kind;
    }

    public enum Kind { INVALID, FORBIDDEN, NOT_FOUND, CONFLICT }
}

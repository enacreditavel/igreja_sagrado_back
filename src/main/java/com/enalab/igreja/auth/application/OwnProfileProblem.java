package com.enalab.igreja.auth.application;

public class OwnProfileProblem extends RuntimeException {
    public enum Code {
        INVALID_INPUT, INVALID_CREDENTIALS, NOT_FOUND, CONTACT_UNAVAILABLE, VERIFICATION_INVALID,
        VERIFICATION_EXPIRED, LIMIT_REACHED, DELIVERY_UNAVAILABLE
    }

    private final Code code;

    public OwnProfileProblem(Code code) {
        super(code.name());
        this.code = code;
    }

    public Code code() { return code; }
}

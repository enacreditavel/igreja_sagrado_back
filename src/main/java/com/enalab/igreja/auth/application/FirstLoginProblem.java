package com.enalab.igreja.auth.application;

import lombok.Getter;

@Getter
public class FirstLoginProblem extends RuntimeException {
    private final Code code;

    public FirstLoginProblem(Code code) {
        this.code = code;
    }

    public enum Code {
        INVALID_INPUT, INVALID_CODE, NO_VERIFICATION_CHANNEL, VERIFICATION_NOT_FOUND,
        VERIFICATION_UNAVAILABLE, VERIFICATION_EXPIRED, LIMIT_REACHED, DELIVERY_UNAVAILABLE
    }
}

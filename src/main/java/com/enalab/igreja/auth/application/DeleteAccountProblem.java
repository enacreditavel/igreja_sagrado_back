package com.enalab.igreja.auth.application;

import lombok.Getter;

@Getter
public class DeleteAccountProblem extends RuntimeException {
    private final Code code;

    public DeleteAccountProblem(Code code) {
        this.code = code;
    }

    public enum Code { INVALID_INPUT, USERNAME_MISMATCH, CONFIRMATION_FAILED, USER_NOT_FOUND,
        SELF_DELETION, PROTECTED_ACCOUNT, LIMIT_REACHED }
}

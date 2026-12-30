package com.enalab.igreja.auth.application;

public class RegistrationProblem extends RuntimeException {
    public RegistrationProblem(Code code) {
        super(code.name());
    }

    public enum Code { INVALID_INPUT }
}

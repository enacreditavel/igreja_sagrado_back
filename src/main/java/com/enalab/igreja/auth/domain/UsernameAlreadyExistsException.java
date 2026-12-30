package com.enalab.igreja.auth.domain;

public class UsernameAlreadyExistsException extends RuntimeException {
    public UsernameAlreadyExistsException(Throwable cause) {
        super("Já existe uma conta com esse nome de usuário.", cause);
    }
}

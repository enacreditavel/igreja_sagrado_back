package com.enalab.igreja.auth.domain;

public class ProfileNameAlreadyExistsException extends RuntimeException {
    public ProfileNameAlreadyExistsException(Throwable cause) {
        super("Já existe um perfil com esse nome.", cause);
    }
}

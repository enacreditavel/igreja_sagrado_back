package com.enalab.igreja.auth.infrastructure.security;

import com.enalab.igreja.auth.application.InitializeAdministrator;
import com.enalab.igreja.auth.application.ManageUsers;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Component
@ConditionalOnNotWebApplication
@ConditionalOnProperty(name = "igreja.auth.recovery.initial-admin", havingValue = "true")
class AdministratorRecovery implements ApplicationRunner {
    private final ManageUsers users;

    AdministratorRecovery(ManageUsers users) {
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) {
        var console = System.console();
        if (console == null) {
            throw new IllegalStateException("Execute a recuperação diretamente em um terminal interativo.");
        }

        char[] password = console.readPassword("Nova senha do primeiro administrador: ");
        char[] confirmation = null;
        try {
            confirmation = console.readPassword("Confirme a nova senha: ");
            if (password == null || !Arrays.equals(password, confirmation)) {
                throw new IllegalArgumentException("A confirmação da senha não corresponde.");
            }
            users.resetPassword(InitializeAdministrator.INITIAL_USER_ID, new String(password));
            console.printf("Senha do primeiro administrador redefinida.%n");
        } catch (ManageUsers.InvalidPasswordException ex) {
            throw new IllegalArgumentException("Informe uma senha de 8 caracteres ou mais, com até 72 bytes em UTF-8.");
        } catch (ManageUsers.UserNotFoundException ex) {
            throw new IllegalStateException("O primeiro administrador ainda não existe nesta base.");
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
            if (confirmation != null) {
                Arrays.fill(confirmation, '\0');
            }
        }
    }
}

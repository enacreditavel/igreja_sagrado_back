package com.enalab.igreja.auth.infrastructure.security;

import com.enalab.igreja.auth.application.InitializeAdministrator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnWebApplication
class AdminBootstrap implements ApplicationRunner {
    private final InitializeAdministrator initialize;
    private final String username;
    private final String password;
    private final String email;

    AdminBootstrap(InitializeAdministrator initialize,
                   @Value("${igreja.auth.admin.username:}") String username,
                   @Value("${igreja.auth.admin.password:}") String password,
                   @Value("${igreja.auth.admin.email:}") String email) {
        this.initialize = initialize;
        this.username = username;
        this.password = password;
        this.email = email;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!username.isEmpty() || !password.isEmpty() || !email.isEmpty()) {
            initialize.execute(username, password, email);
        }
    }
}

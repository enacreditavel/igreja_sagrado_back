package com.enalab.igreja.auth.infrastructure.security;

import com.enalab.igreja.auth.application.ManageUsers;
import com.enalab.igreja.auth.domain.UserId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@ConditionalOnNotWebApplication
@ConditionalOnProperty(name = "igreja.auth.provision.superuser-id")
class SuperuserProvisioning implements ApplicationRunner {
    private final ManageUsers users;
    private final UUID userId;

    SuperuserProvisioning(ManageUsers users, @Value("${igreja.auth.provision.superuser-id}") UUID userId) {
        this.users = users;
        this.userId = userId;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            users.provisionSuperuser(UserId.generate(userId));
            System.out.println("Perfil de superusuário provisionado.");
        } catch (ManageUsers.UserNotFoundException ex) {
            throw new IllegalStateException("A conta de destino não existe nesta base.");
        }
    }
}

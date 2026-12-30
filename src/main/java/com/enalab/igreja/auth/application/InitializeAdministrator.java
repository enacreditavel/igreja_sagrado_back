package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.domain.PasswordPolicy;
import com.enalab.igreja.auth.domain.Permission;
import com.enalab.igreja.auth.domain.Profile;
import com.enalab.igreja.auth.domain.ProfileId;
import com.enalab.igreja.auth.domain.User;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.domain.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InitializeAdministrator {
    public static final UserId INITIAL_USER_ID = UserId.generate(
            UUID.fromString("c5617aba-a8ad-42c9-bb03-66e1e15f7ca1"));
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final ObjectProvider<DemoAccounts> demoAccounts;

    interface DemoAccounts {
        void create(UUID approver);
    }

    @Transactional
    public void execute(String username, String password, String email) {
        if (users.hasUsers()) {
            return;
        }
        if (username.isBlank() || email.isBlank() || username.length() > 255 || email.length() > 255
                || !PasswordPolicy.isValid(password)) {
            throw new IllegalArgumentException("Configure o usuário, o e-mail e uma senha de pelo menos 8 caracteres e até 72 bytes em UTF-8 para o primeiro administrador.");
        }

        var profile = Profile.builder()
                .profileId(ProfileId.generate())
                .name(Profile.ADMIN_NAME)
                .build();
        profile.addPermission(Permission.create(Permission.ADMIN_AUTHORITY));

        var admin = User.builder()
                .userId(INITIAL_USER_ID)
                .parishRole(ParishRole.SUPERUSER)
                .username(username.trim().toLowerCase(Locale.ROOT))
                .email(email.trim())
                .name("Administrador")
                .password(passwords.encode(password))
                .createdAt(Instant.now())
                .build();
        admin.addProfile(profile);
        users.saveFirstAdministrator(admin);
        demoAccounts.ifAvailable(demo -> demo.create(admin.getUserId().id()));
    }
}

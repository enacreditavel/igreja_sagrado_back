package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.AccountVerificationRepository;
import com.enalab.igreja.auth.domain.ParishRole;
import com.enalab.igreja.auth.domain.User;
import com.enalab.igreja.auth.domain.UserId;
import com.enalab.igreja.auth.domain.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

import static com.enalab.igreja.auth.application.DeleteAccountProblem.Code.*;

@Service
public class DeleteAccount {
    private final UserRepository users;
    private final AccountVerificationRepository accountData;
    private final RegistrationLimits limits;
    private final PasswordEncoder passwords;
    private final TransactionTemplate transaction;

    DeleteAccount(UserRepository users, AccountVerificationRepository accountData, RegistrationLimits limits,
            PasswordEncoder passwords, PlatformTransactionManager manager) {
        this.users = users;
        this.accountData = accountData;
        this.limits = limits;
        this.passwords = passwords;
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public void execute(AccessActor actor, UUID targetId, String targetUsername, String operatorPassword, String origin) {
        if (actor.parishRole() != ParishRole.SUPERUSER) {
            throw new AccessDeniedException("Acesso administrativo insuficiente.");
        }
        if (actor.id().equals(targetId)) {
            throw new DeleteAccountProblem(SELF_DELETION);
        }
        if (InitializeAdministrator.INITIAL_USER_ID.id().equals(targetId)) {
            throw new DeleteAccountProblem(PROTECTED_ACCOUNT);
        }
        if (!limits.consumeOrigin("delete-account", origin, 30)
                || !limits.consumeFor("delete-account:actor:" + actor.id(), 12)) {
            throw new DeleteAccountProblem(LIMIT_REACHED);
        }

        transaction.executeWithoutResult(tx -> {
            User operator;
            User target;
            if (actor.id().compareTo(targetId) < 0) {
                operator = lock(actor.id());
                target = lock(targetId);
            } else {
                target = lock(targetId);
                operator = lock(actor.id());
            }
            if (operator.getParishRole() != ParishRole.SUPERUSER) {
                throw new AccessDeniedException("Acesso administrativo insuficiente.");
            }
            if (!target.getUsername().equals(targetUsername)) {
                throw new DeleteAccountProblem(USERNAME_MISMATCH);
            }
            if (!passwords.matches(operatorPassword, operator.getPassword())) {
                throw new DeleteAccountProblem(CONFIRMATION_FAILED);
            }
            accountData.removePersonalData(targetId);
            users.anonymize(target.getUserId(), Instant.now());
        });
    }

    private User lock(UUID id) {
        return users.findForProfileUpdate(UserId.generate(id))
                .orElseThrow(() -> new DeleteAccountProblem(USER_NOT_FOUND));
    }
}

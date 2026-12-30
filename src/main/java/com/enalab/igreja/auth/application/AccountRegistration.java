package com.enalab.igreja.auth.application;

import com.enalab.igreja.auth.domain.*;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static com.enalab.igreja.auth.application.RegistrationProblem.Code.*;

@Service
public class AccountRegistration {
    private final ManageUsers users;
    private final ManageMemberships memberships;
    private final AccountVerificationRepository verification;
    private final boolean localTest;
    private final boolean optionalDetails;

    AccountRegistration(ManageUsers users, ManageMemberships memberships,
                        AccountVerificationRepository verification, Environment environment) {
        this.users = users;
        this.memberships = memberships;
        this.verification = verification;
        this.localTest = environment.matchesProfiles("first-login-local");
        this.optionalDetails = localTest && environment.matchesProfiles("dev-h2");
    }

    public boolean profileDetailsRequired() {
        return !optionalDetails;
    }

    @Transactional
    public ManageUsers.UserOutput create(Input input, boolean publicRegistration) {
        Set<UUID> organizationIds = input.organizationIds() == null ? Set.of() : input.organizationIds();
        var details = optionalDetails ? optionalContact(input, publicRegistration) : requiredContact(input, publicRegistration);
        if (!PasswordPolicy.isValid(input.password()) || input.username().strip().toLowerCase(Locale.ROOT).startsWith("~deleted~")) {
            throw new RegistrationProblem(INVALID_INPUT);
        }
        if (publicRegistration) {
            try {
                memberships.validateActiveSelection(organizationIds);
            } catch (MembershipAccessException ex) {
                throw new RegistrationProblem(INVALID_INPUT);
            }
        }
        var user = users.create(new ManageUsers.CreateUserInput(details.name(), input.username(),
                details.email().strip().toLowerCase(Locale.ROOT), details.phone(), details.address(), input.password(),
                publicRegistration && !localTest ? Set.of() : organizationIds));
        if (details.structuredAddress() != null) {
            verification.saveAddress(user.id(), details.structuredAddress());
        }
        if (publicRegistration && !localTest) {
            verification.deferOrganizations(user.id(), organizationIds);
        }
        return user;
    }

    private Contact requiredContact(Input input, boolean publicRegistration) {
        if (!validText(input.name(), 255) || !validText(input.email(), 255) || !validText(input.phone(), 32)) {
            throw new RegistrationProblem(INVALID_INPUT);
        }
        if (input.structuredAddress() != null) {
            var structured = normalizeAddress(input.structuredAddress());
            String phone = normalizePhone(input.phone());
            if (phone == null) {
                throw new RegistrationProblem(INVALID_INPUT);
            }
            return new Contact(input.name(), input.email(), phone, structured.display(), structured);
        }
        if (publicRegistration || !validText(input.legacyAddress(), 500)
                || !input.phone().matches("\\+?(?:[ .()\\-]*[0-9]){8,15}[ .()\\-]*")) {
            throw new RegistrationProblem(INVALID_INPUT);
        }
        return new Contact(input.name(), input.email(), input.phone(), input.legacyAddress(), null);
    }

    private Contact optionalContact(Input input, boolean publicRegistration) {
        String name = input.name() == null ? "" : input.name();
        String email = input.email() == null ? "" : input.email();
        String phone = null;
        if (input.phone() != null && !input.phone().isBlank()) {
            if (input.legacyAddress() != null && !input.legacyAddress().isBlank()
                    && input.phone().matches("\\+?(?:[ .()\\-]*[0-9]){8,15}[ .()\\-]*")) {
                phone = input.phone().strip();
            } else {
                phone = normalizePhone(input.phone());
            }
            if (phone == null) {
                throw new RegistrationProblem(INVALID_INPUT);
            }
        }
        if (input.structuredAddress() != null) {
            var structured = normalizePartialAddress(input.structuredAddress());
            String display = structured.partialDisplay();
            if (!display.isEmpty()) {
                return new Contact(name, email, phone, display, structured);
            }
        }
        if (input.legacyAddress() != null && !input.legacyAddress().isBlank()) {
            if (publicRegistration || !validText(input.legacyAddress(), 500)) {
                throw new RegistrationProblem(INVALID_INPUT);
            }
            return new Contact(name, email, phone, input.legacyAddress(), null);
        }
        return new Contact(name, email, phone, null, null);
    }

    private BrazilianAddress normalizePartialAddress(BrazilianAddress address) {
        if (tooLong(address.postalCode(), 10) || tooLong(address.street(), 100)
                || tooLong(address.number(), 15) || tooLong(address.complement(), 80)
                || tooLong(address.neighborhood(), 80) || tooLong(address.city(), 80) || tooLong(address.state(), 2)) {
            throw new RegistrationProblem(INVALID_INPUT);
        }
        try {
            return address.normalizedPartial();
        } catch (IllegalArgumentException ex) {
            throw new RegistrationProblem(INVALID_INPUT);
        }
    }

    static BrazilianAddress normalizeAddress(BrazilianAddress address) {
        if (!validText(address.postalCode(), 10) || !validText(address.street(), 100)
                || !validText(address.number(), 15) || !validText(address.neighborhood(), 80)
                || !validText(address.city(), 80) || !validText(address.state(), 2)
                || (address.complement() != null && address.complement().length() > 80)) {
            throw new RegistrationProblem(INVALID_INPUT);
        }
        try {
            return address.normalized();
        } catch (IllegalArgumentException ex) {
            throw new RegistrationProblem(INVALID_INPUT);
        }
    }

    private static boolean validText(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }

    private boolean tooLong(String value, int max) {
        return value != null && value.length() > max;
    }

    static String normalizePhone(String phone) {
        if (phone == null) {
            return null;
        }
        String raw = phone.strip();
        if (!raw.matches("[+]?[0-9() .-]{11,27}")) {
            return null;
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (!raw.startsWith("+") && digits.matches("[1-9][0-9]9[0-9]{8}")) {
            return "+55" + digits;
        }
        return digits.matches("55[1-9][0-9]9[0-9]{8}") ? "+" + digits : null;
    }

    static String normalizeEmail(String raw) {
        if (raw == null) {
            return null;
        }
        String email = raw.strip().toLowerCase(Locale.ROOT);
        return email.matches("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+") ? email : null;
    }

    public record Input(String name, String username, String password, String email, String phone,
                        BrazilianAddress structuredAddress, String legacyAddress, Set<UUID> organizationIds) {}
    private record Contact(String name, String email, String phone, String address, BrazilianAddress structuredAddress) {}
}

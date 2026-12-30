package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.AccountRegistration;
import com.enalab.igreja.auth.application.RegistrationProblem;
import com.enalab.igreja.auth.domain.BrazilianAddress;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

import java.util.Set;
import java.util.UUID;

record AccountRegistrationRequest(
        @Size(max = 255) String name,
        @NotBlank @Size(max = 255) String username,
        @NotBlank @Size(max = 72) String password,
        @Email @Size(max = 255) String email,
        @Size(max = 32) String phone,
        JsonNode address,
        @Size(max = 100) Set<@NotNull UUID> organizationIds) {

    AccountRegistrationRequest {
        if (email != null && email.isBlank()) {
            email = null;
        }
    }

    AccountRegistration.Input toInput() {
        if (address == null || address.isNull()) {
            return new AccountRegistration.Input(name, username, password, email, phone, null, null,
                    organizationIds);
        }
        if (address.isString()) {
            return new AccountRegistration.Input(name, username, password, email, phone, null, address.asText(),
                    organizationIds);
        }
        if (!address.isObject()) {
            throw new RegistrationProblem(RegistrationProblem.Code.INVALID_INPUT);
        }
        var structured = new BrazilianAddress(field("postalCode"), field("street"), field("number"),
                field("complement"), field("neighborhood"), field("city"), field("state"));
        return new AccountRegistration.Input(name, username, password, email, phone, structured, null, organizationIds);
    }

    private String field(String key) {
        JsonNode value = address.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isString()) {
            throw new RegistrationProblem(RegistrationProblem.Code.INVALID_INPUT);
        }
        return value.asText();
    }
}

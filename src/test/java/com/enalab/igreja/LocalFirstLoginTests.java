package com.enalab.igreja;

import com.enalab.igreja.auth.domain.RegistrationDelivery;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

@ActiveProfiles({"first-login-local", "dev-h2"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:igreja_first_login_local;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.type.preferred_uuid_jdbc_type=BINARY",
        "igreja.auth.jwt.secret=dGVzdC1rZXktZm9yLWxvY2FsLWZpcnN0LWxvZ2luLW9ubHk=",
        "igreja.auth.admin.username=local-creator",
        "igreja.auth.admin.password=LocalTeste8!",
        "igreja.auth.admin.email=creator@example.test"
})
class LocalFirstLoginTests {
    private static final String LOGIN = "/api/auth/login";
    private static final String PASSWORD = "LocalTeste8!";

    @LocalServerPort int port;
    @Autowired JdbcTemplate sql;
    @MockitoBean RegistrationDelivery delivery;
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void bootstrapsActiveDemoRolesWithEachIdentifierAsNameAndPassword() throws Exception {
        var roles = Map.of("musica_coord", "COORDINATOR", "euca_int_1", "MEMBER", "terco_coord", "COORDINATOR",
                "ejc_musica_lider", "LEADER", "mae_rainha_lider", "LEADER");
        for (var entry : roles.entrySet()) {
            var login = send(LOGIN, Map.of("username", entry.getKey(), "password", entry.getKey()), null);
            assertThat(login.statusCode()).isEqualTo(200);
            var session = body(send("/api/auth/me", null, login.headers().firstValue("Authorization").orElseThrow()));
            assertThat(session.get("parishRole").asText()).isEqualTo("USER");
            assertThat(session.get("memberships").get(0).get("status").asText()).isEqualTo("APPROVED");
            assertThat(session.get("memberships").get(0).get("role").asText()).isEqualTo(entry.getValue());
            assertThat(session.get("memberships").get(0).get("active").asBoolean()).isTrue();
            assertThat(sql.queryForObject("SELECT name FROM users WHERE username = ?", String.class, entry.getKey()))
                    .isEqualTo(entry.getKey());
            assertThat(sql.queryForObject("SELECT password FROM users WHERE username = ?", String.class, entry.getKey()))
                    .isNotEqualTo(entry.getKey());
        }
        verifyNoInteractions(delivery);
    }

    @Test
    void createsPublicAndAdministrativeAccountsWithOnlyLoginCredentials() throws Exception {
        var options = send("/api/auth/registration/options", null, null);
        assertThat(options.statusCode()).isEqualTo(200);
        assertThat(body(options).get("profileDetailsRequired").asBoolean()).isFalse();

        var owner = send(LOGIN, credentials("local-creator"), null);
        assertThat(owner.statusCode()).isEqualTo(200);
        String admin = owner.headers().firstValue("Authorization").orElseThrow();
        assertThat(send("/api/auth/registration", credentials("minimal-public"), null).statusCode()).isEqualTo(201);
        assertThat(send("/api/v1/users", credentials("minimal-admin"), admin).statusCode()).isEqualTo(201);
        for (String username : List.of("minimal-public", "minimal-admin")) {
            var login = send(LOGIN, credentials(username), null);
            assertThat(login.statusCode()).isEqualTo(200);
            assertThat(body(login).hasNonNull("token")).isTrue();
            assertThat(sql.queryForObject("""
                    SELECT COUNT(*) FROM users WHERE username = ? AND name = '' AND email = ''
                    AND phone IS NULL AND address IS NULL
                    """, Integer.class, username)).isEqualTo(1);
        }
        verifyNoInteractions(delivery);
    }

    @Test
    void validatesSuppliedDetailsAndStoresOnlyProvidedAddressFields() throws Exception {
        String endpoint = "/api/auth/registration";
        var partial = Map.of("username", "partial", "password", PASSWORD,
                "email", "", "phone", "", "address", Map.of("postalCode", "01.234-567", "state", "sp"));
        assertThat(send(endpoint, partial, null).statusCode()).isEqualTo(201);
        assertThat(sql.queryForObject("""
                SELECT COUNT(*) FROM account_addresses a JOIN users u ON u.id = a.user_id
                WHERE u.username = 'partial' AND a.postal_code = '01234567' AND a.state = 'SP'
                    AND a.street IS NULL AND a.city IS NULL
                """, Integer.class)).isEqualTo(1);
        for (var invalid : List.of(Map.of("email", "invalido"), Map.of("phone", "123"),
                Map.of("address", Map.of("postalCode", "123")), Map.of("address", Map.of("state", "XX")))) {
            var request = new java.util.HashMap<String, Object>();
            request.putAll(credentials("invalid-optional"));
            request.putAll(invalid);
            assertThat(send(endpoint, request, null).statusCode()).isEqualTo(400);
        }
    }

    @Test
    void sharedContactsAllowPasswordLoginAndPreservePendingRequestsWithoutOtp() throws Exception {
        for (String username : List.of("local-first", "local-second")) {
            var registration = send("/api/auth/registration", Map.of(
                    "username", username, "name", "Conta de teste", "password", PASSWORD,
                    "email", "shared@example.test", "phone", "+5511912344567",
                    "organizationIds", List.of("de3463be-4344-4b2c-9a06-c8680a431341"),
                    "address", Map.of("postalCode", "01.234-567", "street", "Rua de Teste", "number", "S/N",
                            "neighborhood", "Bairro", "city", "São Paulo", "state", "SP")), null);
            assertThat(registration.statusCode()).isEqualTo(201);
            assertThat(sql.queryForObject("""
                    SELECT status FROM organization_memberships m
                    JOIN users u ON m.user_id = u.id WHERE u.username = ?
                    """, String.class, username)).isEqualTo("PENDING");

            assertThat(send(LOGIN, Map.of("username", username, "password", "Errada8!"), null).statusCode())
                    .isEqualTo(401);
            var login = send(LOGIN, Map.of("username", username, "password", PASSWORD), null);
            assertThat(login.statusCode()).isEqualTo(200);
            assertThat(body(login).hasNonNull("token")).isTrue();
            var session = send("/api/auth/me", null, login.headers().firstValue("Authorization").orElseThrow());
            assertThat(session.statusCode()).isEqualTo(200);
            assertThat(body(session).get("memberships").get(0).get("status").asText()).isEqualTo("PENDING");
        }

        for (String table : List.of("first_login_attempts", "account_contact_verifications",
                "local_contact_verifications", "deferred_organization_requests")) {
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).isZero();
        }

        var route = LOGIN + "/verification/" + UUID.randomUUID();
        assertThat(send(route + "/send", Map.of("channel", "EMAIL"), null).statusCode()).isIn(403, 404);
        assertThat(send(route + "/resend", Map.of(), null).statusCode()).isIn(403, 404);
        assertThat(send(route + "/verify", Map.of("code", "123456"), null).statusCode()).isIn(403, 404);
        verifyNoInteractions(delivery);
    }

    private JsonNode body(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

    private Map<String, String> credentials(String username) {
        return Map.of("username", username, "password", PASSWORD);
    }

    private HttpResponse<String> send(String path, Object payload, String authorization) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        if (payload == null) {
            request.GET();
        } else {
            request.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)));
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}

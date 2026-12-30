package com.enalab.igreja;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.modulith.core.ApplicationModules;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.DriverManager;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:igreja;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.properties.hibernate.type.preferred_uuid_jdbc_type=BINARY",
        "igreja.auth.jwt.secret=dGVzdC1rZXktZm9yLWludGVncmF0aW9uLXRlc3RzLW9ubHk=",
        "igreja.auth.admin.username=admin",
        "igreja.auth.admin.password=Teste8!A",
        "igreja.auth.admin.email=admin@example.test"
})
class AuthenticationTests {
    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate database;

    private final HttpClient client = HttpClient.newHttpClient();

    @BeforeEach
    void markTestAdministratorAsPreviouslyVerified() {
        fixtureVerification("admin");
    }

    @Test
    void authenticatesAdministratorAndProtectsUserEndpoint() throws Exception {
        var login = send(request("/api/auth/login")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"username":"admin","password":"Teste8!A"}
                        """))
                .build());

        assertThat(login.statusCode()).isEqualTo(200);
        String authorization = login.headers().firstValue("Authorization").orElseThrow();
        assertThat(authorization).startsWith("Bearer ");
        assertThat(login.body()).contains(authorization.substring(7));

        var authenticated = send(request("/api/auth/me").header("Authorization", authorization).GET().build());
        assertThat(authenticated.statusCode()).isEqualTo(200);
        assertThat(authenticated.body()).contains("admin", "ROLE_HOMELANDER");

        assertThat(send(request("/api/auth/me").GET().build()).statusCode()).isEqualTo(401);
        assertThat(send(request("/api/auth/me")
                .header("Authorization", "Bearer invalid").GET().build()).statusCode()).isEqualTo(401);
    }

    @Test
    void redirectsBrowserNavigationToFrontendWithoutChangingJsonAuthentication() throws Exception {
        var browser = send(request("/api/auth/me")
                .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                .GET().build());
        var api = send(request("/api/auth/me")
                .header("Accept", "application/json")
                .GET().build());

        assertThat(browser.statusCode()).isEqualTo(302);
        assertThat(browser.headers().firstValue("Location")).contains("http://localhost:5173/sessao");
        assertThat(api.statusCode()).isEqualTo(401);
    }

    @Test
    void rejectsInvalidCredentialsAndMalformedJson() throws Exception {
        var invalidCredentials = request("/api/auth/login")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"username":"admin","password":"errada"}
                        """))
                .build();
        var malformedJson = request("/api/auth/login")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{"))
                .build();

        assertThat(send(invalidCredentials).statusCode()).isEqualTo(401);
        assertThat(send(malformedJson).statusCode()).isEqualTo(400);
    }

    @Test
    void administratorCreatesListsAndResetsUsers() throws Exception {
        String administrator = loginAs("admin", "Teste8!A").headers().firstValue("Authorization").orElseThrow();
        String endpoint = "/api/v1/users";
        String registration = """
                {"name":"Voluntária","username":" Voluntaria ","email":"voluntaria@example.test",
                 "phone":"+55 (11) 91234-5678","address":"Rua da Comunidade, 10","password":"Inicial8!"}
                """;

        assertThat(send(jsonRequest(endpoint, "POST", null, registration)).statusCode()).isEqualTo(401);

        var created = send(jsonRequest(endpoint, "POST", administrator, registration));
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("voluntaria@example.test", "+55 (11) 91234-5678",
                "Rua da Comunidade, 10").doesNotContain("password", "Inicial8!");
        String id = new tools.jackson.databind.json.JsonMapper().readTree(created.body()).get("id").asText();
        assertThat(send(jsonRequest(endpoint, "POST", administrator, registration)).statusCode()).isEqualTo(409);
        assertThat(send(request(endpoint).header("Authorization", administrator).GET().build()).body())
                .contains(id, "voluntaria");

        var userLogin = loginAs("voluntaria", "Inicial8!");
        assertThat(userLogin.statusCode()).isEqualTo(200);
        String userAuthorization = userLogin.headers().firstValue("Authorization").orElseThrow();
        assertThat(send(request(endpoint).header("Authorization", userAuthorization).GET().build()).statusCode())
                .isEqualTo(403);
        assertThat(send(jsonRequest(endpoint, "POST", userAuthorization, registration)).statusCode()).isEqualTo(403);

        String resetEndpoint = endpoint + "/" + id + "/password";
        assertThat(send(jsonRequest(resetEndpoint, "PUT", userAuthorization, "{\"password\":\"NovaSenha8!\"}"))
                .statusCode()).isEqualTo(403);
        assertThat(send(jsonRequest(resetEndpoint, "PUT", administrator, "{\"password\":\"curta\"}"))
                .statusCode()).isEqualTo(400);
        assertThat(send(jsonRequest(resetEndpoint, "PUT", administrator, "{\"password\":\"NovaSenha8!\"}"))
                .statusCode()).isEqualTo(204);
        assertThat(send(request("/api/auth/me").header("Authorization", userAuthorization).GET().build())
                .statusCode()).isEqualTo(401);
        assertThat(loginAs("voluntaria", "Inicial8!").statusCode()).isEqualTo(401);
        assertThat(loginAs("voluntaria", "NovaSenha8!").statusCode()).isEqualTo(200);
        assertThat(send(jsonRequest(endpoint + "/00000000-0000-0000-0000-000000000001/password",
                "PUT", administrator, "{\"password\":\"NovaSenha8!\"}")).statusCode()).isEqualTo(404);
    }

    @Test
    void rejectsMissingOrInvalidContactDetails() throws Exception {
        String administrator = loginAs("admin", "Teste8!A").headers().firstValue("Authorization").orElseThrow();
        String registration = """
                {"name":"Outro usuário","username":"outro","email":"outro@example.test",
                 "phone":"11912345678","address":"Rua da Comunidade, 20","password":"Inicial8!"}
                """;
        var invalidEmail = registration.replace("outro@example.test", "email-invalido");
        var invalidPhone = registration.replace("11912345678", "telefone");
        var missingAddress = registration.replace("Rua da Comunidade, 20", "");

        for (String invalid : java.util.List.of(invalidEmail, invalidPhone, missingAddress)) {
            assertThat(send(jsonRequest("/api/v1/users", "POST", administrator, invalid)).statusCode())
                    .isEqualTo(400);
        }
    }

    private HttpResponse<String> loginAs(String username, String password) throws Exception {
        fixtureVerification(username);
        String body = """
                {"username":"%s","password":"%s"}
                """.formatted(username, password);
        return send(jsonRequest("/api/auth/login", "POST", null, body));
    }

    private HttpRequest jsonRequest(String path, String method, String authorization, String body) {
        var builder = request(path).header("Content-Type", "application/json");
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build();
    }

    @Test
    void administratorManagesProfilesAndPermissionsOfExistingUsers() throws Exception {
        String admin = signIn("admin", "Teste8!A");
        var catalogResponse = send(request("/api/v1/permissions").header("Authorization", admin).GET().build());
        assertThat(catalogResponse.statusCode()).isEqualTo(200);
        var catalog = new tools.jackson.databind.json.JsonMapper().readTree(catalogResponse.body());
        assertThat(catalogResponse.body()).contains("FINANCE_READ", "MUSIC_WRITE", "USER_READ")
                .doesNotContain("HOMELANDER");

        String userReadId = java.util.stream.StreamSupport.stream(catalog.spliterator(), false)
                .filter(permission -> permission.get("name").asText().equals("USER_READ"))
                .findFirst().orElseThrow().get("id").asText();
        String profileEndpoint = "/api/v1/profiles";
        String profileRequest = """
                {"name":"Secretaria","permissionIds":["%s"]}
                """.formatted(userReadId);
        var profile = send(jsonRequest(profileEndpoint, "POST", admin, profileRequest));
        assertThat(profile.statusCode()).isEqualTo(201);
        assertThat(profile.body()).contains("SECRETARIA", "USER_READ", "\"protected\":false");
        String profileId = idFrom(profile);
        assertThat(send(jsonRequest(profileEndpoint, "POST", admin, profileRequest)).statusCode()).isEqualTo(409);
        assertThat(send(jsonRequest(profileEndpoint, "POST", admin, """
                {"name":"Inválido","permissionIds":["00000000-0000-0000-0000-000000000001"]}
                """)).statusCode()).isEqualTo(400);
        assertThat(send(jsonRequest(profileEndpoint, "POST", admin, """
                {"name":"Admin","permissionIds":[]}
                """)).statusCode()).isEqualTo(400);

        var allProfiles = send(request(profileEndpoint).header("Authorization", admin).GET().build());
        assertThat(allProfiles.statusCode()).isEqualTo(200);
        var profileList = new tools.jackson.databind.json.JsonMapper().readTree(allProfiles.body());
        var protectedProfile = java.util.stream.StreamSupport.stream(profileList.spliterator(), false)
                .filter(entry -> entry.get("protected").asBoolean())
                .findFirst().orElseThrow();
        String protectedProfileId = protectedProfile.get("id").asText();
        assertThat(send(jsonRequest(profileEndpoint + "/" + protectedProfileId + "/permissions", "PUT", admin,
                "{\"permissionIds\":[]}")).statusCode()).isEqualTo(400);
        String adminPermission = protectedProfile.get("permissions").get(0).get("id").asText();
        assertThat(send(jsonRequest(profileEndpoint, "POST", admin, """
                {"name":"Escala indevida","permissionIds":["%s"]}
                """.formatted(adminPermission))).statusCode()).isEqualTo(400);

        String usersEndpoint = "/api/v1/users";
        var newUser = send(jsonRequest(usersEndpoint, "POST", admin, """
                {"name":"Pessoa","username":"secretaria","email":"secretaria@example.test",
                 "phone":"11912345678","address":"Rua 12","password":"Inicial8!"}
                """));
        assertThat(newUser.statusCode()).isEqualTo(201);
        String userId = idFrom(newUser);
        String assignments = usersEndpoint + "/" + userId + "/profiles";
        String user = signIn("secretaria", "Inicial8!");
        assertThat(send(request(usersEndpoint).header("Authorization", user).GET().build()).statusCode())
                .isEqualTo(403);
        assertThat(send(jsonRequest(assignments, "PUT", user, "{\"profileIds\":[]}")).statusCode()).isEqualTo(403);
        assertThat(send(jsonRequest(assignments, "PUT", admin, """
                {"profileIds":["%s"]}
                """.formatted(protectedProfileId))).statusCode()).isEqualTo(400);

        var assigned = send(jsonRequest(assignments, "PUT", admin, """
                {"profileIds":["%s"]}
                """.formatted(profileId)));
        assertThat(assigned.statusCode()).isEqualTo(200);
        assertThat(assigned.body()).contains("SECRETARIA", profileId);
        assertThat(send(request(usersEndpoint).header("Authorization", user).GET().build()).body())
                .contains(profileId, "SECRETARIA");
        assertThat(send(request("/api/auth/me").header("Authorization", user).GET().build()).body())
                .contains("ROLE_USER_READ");
        assertThat(send(jsonRequest(profileEndpoint, "POST", user, profileRequest)).statusCode()).isEqualTo(403);
        assertThat(send(jsonRequest(usersEndpoint, "POST", user, """
                {"name":"Sem acesso","username":"negado","email":"negado@example.test",
                 "phone":"11912345678","address":"Rua 12","password":"Inicial8!"}
                """)).statusCode()).isEqualTo(403);

        assertThat(send(jsonRequest(profileEndpoint + "/" + profileId + "/permissions", "PUT", admin,
                "{\"permissionIds\":[]}")).statusCode()).isEqualTo(200);
        assertThat(send(request(usersEndpoint).header("Authorization", user).GET().build()).statusCode())
                .isEqualTo(403);
        assertThat(send(jsonRequest(assignments, "PUT", admin, "{\"profileIds\":[]}")).body())
                .contains("\"profiles\":[]");

        var adminInfo = send(request("/api/auth/me").header("Authorization", admin).GET().build());
        var preserved = send(jsonRequest(usersEndpoint + "/" + idFrom(adminInfo) + "/profiles", "PUT", admin,
                "{\"profileIds\":[]}"));
        assertThat(preserved.statusCode()).isEqualTo(200);
        assertThat(preserved.body()).contains(protectedProfileId, "\"protected\":true");
        assertThat(send(request(profileEndpoint).header("Authorization", admin).GET().build()).statusCode())
                .isEqualTo(200);
    }

    private String signIn(String username, String password) throws Exception {
        var response = loginAs(username, password);
        assertThat(response.statusCode()).isEqualTo(200);
        return response.headers().firstValue("Authorization").orElseThrow();
    }

    private String idFrom(HttpResponse<String> response) throws Exception {
        return new tools.jackson.databind.json.JsonMapper().readTree(response.body()).get("id").asText();
    }

    @Test
    void migratesARegisteredUserWithoutRecreatingTheSchema() throws Exception {
        String url = "jdbc:h2:mem:igreja_legacy;MODE=MySQL";
        try (var database = DriverManager.getConnection(url, "sa", "")) {
            Flyway.configure().dataSource(url, "sa", "").target("1").load().migrate();
            try (var insert = database.prepareStatement("""
                    insert into users (id, username, password, email, name, created_at)
                    values (?, 'legacy', 'existing-credential', 'legacy@example.test', 'Conta de teste', current_timestamp)
                    """)) {
                insert.setBytes(1, new byte[16]);
                assertThat(insert.executeUpdate()).isEqualTo(1);
            }

            Flyway.configure().dataSource(url, "sa", "").load().migrate();
            try (var statement = database.createStatement();
                 var row = statement.executeQuery("""
                         select password, phone, address, password_version from users where username = 'legacy'
                         """)) {
                assertThat(row.next()).isTrue();
                assertThat(row.getString("password")).isEqualTo("existing-credential");
                assertThat(row.getString("phone")).isNull();
                assertThat(row.getString("address")).isNull();
                assertThat(row.getLong("password_version")).isZero();
            }
        }
    }

    @Test
    void verifiesModuleBoundaries() {
        ApplicationModules.of(IgrejaApplication.class).verify();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void fixtureVerification(String username) {
        database.update("""
                INSERT INTO account_contact_verifications (user_id, channel, destination, verified_at)
                SELECT u.id, 'EMAIL', lower(u.email), current_timestamp FROM users u
                WHERE u.username = ? AND NOT EXISTS (
                    SELECT 1 FROM account_contact_verifications v WHERE v.user_id = u.id)
                """, username);
    }
}

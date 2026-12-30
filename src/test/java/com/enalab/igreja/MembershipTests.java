package com.enalab.igreja;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:memberships;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.properties.hibernate.type.preferred_uuid_jdbc_type=BINARY",
        "igreja.auth.jwt.secret=dGVzdC1rZXktZm9yLWludGVncmF0aW9uLXRlc3RzLW9ubHk=",
        "igreja.auth.admin.username=creator",
        "igreja.auth.admin.password=Teste8!A",
        "igreja.auth.admin.email=creator@example.test"
})
class MembershipTests {
    private static final String USERS = "/api/v1/users";
    private static final String ORGANIZATIONS = "/api/v1/organizations";
    private static final String REQUESTS = "/api/v1/membership-requests";
    private static final String NOTIFICATIONS = "/api/v1/membership-notifications";
    private static final String SESSION = "/api/auth/me";
    @Autowired
    JdbcTemplate database;

    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @LocalServerPort
    int port;

    @Test
    void supportsPendingAndActiveMembershipsAndScopedApprovals() throws Exception {
        String superuser = login("creator");
        assertThat(get(SESSION, superuser).get("parishRole").asText()).isEqualTo("SUPERUSER");
        String movement = organization("Movimento Esperança", "MOVEMENT", superuser);
        String pastoral = organization("Pastoral da Acolhida", "PASTORAL", superuser);
        String ministry = organization("Ministério do Acolhimento", "MINISTRY", superuser);
        var group = send(ORGANIZATIONS, "POST", superuser,
                Map.of("name", "Coral Esperança", "type", "MUSIC_GROUP", "movementId", movement));
        assertThat(group.statusCode()).isEqualTo(201);
        var groupData = json.readTree(group.body());
        assertThat(groupData.get("movementId").asText()).isEqualTo(movement);
        assertThat(groupData.get("id").asText()).isNotEqualTo(movement);
        assertThat(groupData.get("musicMinistryId").asText()).isEqualTo("de3463be-4344-4b2c-9a06-c8680a431342");
        assertThat(send(ORGANIZATIONS, "POST", superuser,
                Map.of("name", "Vínculo inválido", "type", "MUSIC_GROUP", "movementId", pastoral)).statusCode())
                .isEqualTo(400);

        String secretaryId = register("secretaria", superuser, null);
        String secretary = login("secretaria");
        assertThat(get(SESSION, secretary).get("memberships").size()).isZero();
        assertThat(get(SESSION, secretary).get("parishRole").asText()).isEqualTo("USER");
        assertThat(send(USERS + "/" + secretaryId + "/parish-role", "PUT", superuser,
                Map.of("parishRole", "ADMIN")).statusCode()).isEqualTo(200);
        var secretarySession = get(SESSION, secretary);
        assertThat(secretarySession.get("parishRole").asText()).isEqualTo("ADMIN");
        assertThat(secretarySession.get("authorities").toString()).doesNotContain("HOMELANDER", "LITURGY", "MUSIC");
        assertThat(secretarySession.get("capabilities").toString()).doesNotContain("ASSIGN_ADMIN");

        String coordinatorId = register("coordenacao", secretary, List.of(movement));
        String coordinator = login("coordenacao");
        String coordinatorRequest = get(SESSION, coordinator).get("memberships").get(0).get("id").asText();
        assertThat(send(REQUESTS + "/" + coordinatorRequest + "/role", "PUT", secretary,
                Map.of("role", "COORDINATOR")).statusCode()).isEqualTo(409);
        assertThat(send(REQUESTS + "/" + coordinatorRequest + "/approval", "PUT", coordinator, null).statusCode())
                .isEqualTo(403);
        assertThat(send(REQUESTS + "/" + coordinatorRequest + "/approval", "PUT", superuser, null).statusCode())
                .isEqualTo(200);

        String volunteerId = register("voluntaria-vinculos", secretary, List.of(movement, pastoral, ministry));
        String volunteer = login("voluntaria-vinculos");
        var pending = get(SESSION, volunteer).get("memberships");
        assertThat(pending.size()).isEqualTo(3);
        for (var item : pending) {
            assertThat(item.get("status").asText()).isEqualTo("PENDING");
            assertThat(item.get("role").isNull()).isTrue();
        }
        assertThat(get(SESSION, volunteer).get("capabilities").size()).isZero();
        assertThat(get(NOTIFICATIONS, coordinator).size()).isZero();
        assertThat(send(USERS, "GET", volunteer, null).statusCode()).isEqualTo(403);

        String movementRequest = findRequest(pending, movement);
        String pastoralRequest = findRequest(pending, pastoral);
        String ministryRequest = findRequest(pending, ministry);
        var approvedBySecretary = send(REQUESTS + "/" + movementRequest + "/approval", "PUT", secretary, null);
        assertThat(approvedBySecretary.statusCode()).isEqualTo(200);
        assertThat(json.readTree(approvedBySecretary.body()).get("approvedBy").asText()).isEqualTo(secretaryId);
        assertThat(send(REQUESTS + "/" + coordinatorRequest + "/role", "PUT", secretary,
                Map.of("role", "COORDINATOR")).statusCode()).isEqualTo(200);
        assertThat(get(SESSION, coordinator).get("memberships").get(0).get("role").asText())
                .isEqualTo("COORDINATOR");

        var notifications = get(NOTIFICATIONS, coordinator);
        var preservedNotice = matching(notifications, item -> item.get("membership").get("id").asText().equals(movementRequest));
        assertThat(preservedNotice.get("type").asText()).isEqualTo("MEMBERSHIP_REQUESTED");
        assertThat(preservedNotice.get("membership").get("status").asText()).isEqualTo("APPROVED");
        assertThat(notifications.toString()).doesNotContain(pastoralRequest, ministryRequest);
        assertThat(get(NOTIFICATIONS, secretary).size()).isZero();
        assertThat(get(REQUESTS, coordinator).toString()).contains(movementRequest).doesNotContain(pastoralRequest);
        assertThat(get(REQUESTS + "?organizationId=" + pastoral, coordinator).size()).isZero();
        assertThat(send(REQUESTS + "/" + pastoralRequest, "GET", coordinator, null).statusCode()).isEqualTo(403);
        assertThat(send(REQUESTS + "/" + pastoralRequest + "/approval", "PUT", coordinator, null).statusCode())
                .isEqualTo(403);
        assertThat(send(REQUESTS + "/" + movementRequest + "/role", "PUT", coordinator,
                Map.of("role", "COORDINATOR")).statusCode()).isEqualTo(403);

        String secondVolunteer = register("segunda-voluntaria", secretary, List.of(movement));
        var movementItems = get(REQUESTS + "?organizationId=" + movement + "&status=PENDING", coordinator);
        String coordinatorApproval = matching(movementItems, item -> item.get("userId").asText().equals(secondVolunteer))
                .get("id").asText();
        var approvedByCoordinator = send(REQUESTS + "/" + coordinatorApproval + "/approval", "PUT", coordinator, null);
        assertThat(approvedByCoordinator.statusCode()).isEqualTo(200);
        assertThat(json.readTree(approvedByCoordinator.body()).get("approvedBy").asText()).isEqualTo(coordinatorId);

        var first = client.sendAsync(request(REQUESTS + "/" + pastoralRequest + "/approval", "PUT", secretary, null),
                HttpResponse.BodyHandlers.ofString());
        var second = client.sendAsync(request(REQUESTS + "/" + pastoralRequest + "/approval", "PUT", superuser, null),
                HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(first, second).join();
        assertThat(first.join().statusCode()).isEqualTo(200);
        assertThat(second.join().statusCode()).isEqualTo(200);
        assertThat(json.readTree(first.join().body()).get("approvedBy").asText())
                .isEqualTo(json.readTree(second.join().body()).get("approvedBy").asText());
        assertThat(StreamSupport.stream(get(NOTIFICATIONS, superuser).spliterator(), false)
                .filter(item -> item.get("membership").get("id").asText().equals(pastoralRequest)).count()).isEqualTo(1);
        assertThat(get(SESSION, volunteer).get("memberships").toString()).contains("\"role\":\"MEMBER\"");
        assertThat(get(REQUESTS + "/" + ministryRequest, volunteer).get("status").asText()).isEqualTo("PENDING");

        assertThat(send(REQUESTS, "POST", volunteer, Map.of("organizationId", movement)).statusCode()).isEqualTo(409);
        assertThat(send(REQUESTS, "POST", volunteer, Map.of("organizationId", groupData.get("id").asText()))
                .statusCode()).isEqualTo(201);
        assertThat(send(USERS + "/" + volunteerId + "/parish-role", "PUT", secretary,
                Map.of("parishRole", "ADMIN")).statusCode()).isEqualTo(403);
        assertThat(send(USERS + "/" + volunteerId + "/parish-role", "PUT", superuser,
                Map.of("parishRole", "SUPERUSER")).statusCode()).isEqualTo(403);
        String creatorId = get(SESSION, superuser).get("id").asText();
        assertThat(send(USERS + "/" + creatorId + "/password", "PUT", secretary,
                Map.of("password", "Troca8!A")).statusCode()).isEqualTo(403);
        assertThat(send(USERS + "/" + creatorId + "/parish-role", "PUT", superuser,
                Map.of("parishRole", "USER")).statusCode()).isEqualTo(409);
        assertThat(send(USERS + "/" + volunteerId + "/parish-role", "PUT", coordinator,
                Map.of("parishRole", "ADMIN")).statusCode()).isEqualTo(403);
        assertThat(send(USERS + "/" + coordinatorId + "/parish-role", "PUT", superuser,
                Map.of("parishRole", "USER")).statusCode()).isEqualTo(200);
    }

    @Test
    void migrationIdentifiesOnlyTheBootstrapAccountAsSuperuser() throws Exception {
        String url = "jdbc:h2:mem:legacy_parish_roles;MODE=MySQL";
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.createStatement()) {
            Flyway.configure().dataSource(url, "sa", "").target("3").load().migrate();
            statement.executeUpdate("""
                    insert into users (id, username, password, email, name, created_at) values
                    (X'C5617ABAA8AD42C9BB0366E1E15F7CA1', 'original', 'old', 'old@example.test', 'Conta original', current_timestamp),
                    (X'00000000000000000000000000000A01', 'other', 'other', 'other@example.test', 'Outra conta', current_timestamp)
                    """);
            statement.executeUpdate("""
                    insert into profiles (id, name) values (X'00000000000000000000000000000B01', 'ADMIN')
                    """);
            statement.executeUpdate("""
                    insert into permissions (permission_entity_id, name)
                    values (X'00000000000000000000000000000C01', 'HOMELANDER')
                    """);
            statement.executeUpdate("""
                    insert into profile_permissions (profile_id, permission_id)
                    values (X'00000000000000000000000000000B01', X'00000000000000000000000000000C01')
                    """);
            statement.executeUpdate("""
                    insert into user_profiles (user_id, profile_id) values
                    (X'C5617ABAA8AD42C9BB0366E1E15F7CA1', X'00000000000000000000000000000B01'),
                    (X'00000000000000000000000000000A01', X'00000000000000000000000000000B01')
                    """);
            Flyway.configure().dataSource(url, "sa", "").load().migrate();
            try (var rows = statement.executeQuery("select username, parish_role from users order by username")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("username")).isEqualTo("original");
                assertThat(rows.getString("parish_role")).isEqualTo("SUPERUSER");
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("username")).isEqualTo("other");
                assertThat(rows.getString("parish_role")).isEqualTo("USER");
            }
        }
    }

    @Test
    void migratesOnlyPreviouslyProvenContactsAndKeepsLegacyAddresses() throws Exception {
        String url = "jdbc:h2:mem:legacy_contact_proof;MODE=MySQL";
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.createStatement()) {
            Flyway.configure().dataSource(url, "sa", "").target("6").load().migrate();
            statement.executeUpdate("""
                    INSERT INTO users (id, username, password, email, phone, name, address, created_at) VALUES
                    (X'00000000000000000000000000000001','verified','x','known@example.test',
                    '+5511912345678','Verificado','Rua 1',CURRENT_TIMESTAMP),
                    (X'00000000000000000000000000000002','legacy','y','unknown@example.test',
                    NULL,'Anterior','Endereço anterior',CURRENT_TIMESTAMP)
                    """);
            statement.executeUpdate("""
                    INSERT INTO registration_details (user_id, postal_code, street, house_number, neighborhood,
                    city, state, verified_channel, verified_contact, verified_at) VALUES
                    (X'00000000000000000000000000000001','01234567','Rua 1','12','Bairro',
                     'São Paulo','SP','SMS','+5511912345678',CURRENT_TIMESTAMP)
                    """);
            Flyway.configure().dataSource(url, "sa", "").load().migrate();
            try (var rows = statement.executeQuery("""
                    SELECT u.username, u.address, v.channel, a.postal_code FROM users u
                    LEFT JOIN account_contact_verifications v ON v.user_id = u.id
                    LEFT JOIN account_addresses a ON a.user_id = u.id
                    ORDER BY u.username
                    """)) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("username")).isEqualTo("legacy");
                assertThat(rows.getString("address")).isEqualTo("Endereço anterior");
                assertThat(rows.getString("channel")).isNull();
                assertThat(rows.getString("postal_code")).isNull();
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("channel")).isEqualTo("SMS");
                assertThat(rows.getString("postal_code")).isEqualTo("01234567");
            }
        }
    }

    @Test
    void rollsBackAccountWhenRegistrationHasAnUnknownOrganization() throws Exception {
        String superuser = login("creator");
        var data = new java.util.HashMap<>(registration("conta-invalida"));
        data.put("organizationIds", List.of("de3463be-4344-4b2c-9a06-c8680a431342",
                "00000000-0000-0000-0000-000000000001"));
        assertThat(send(USERS, "POST", superuser, data).statusCode()).isEqualTo(400);
        assertThat(get(USERS, superuser).toString()).doesNotContain("conta-invalida");
        assertThat(send("/api/auth/login", "POST", null,
                Map.of("username", "conta-invalida", "password", "Teste8!A")).statusCode()).isEqualTo(401);
        assertThat(send(ORGANIZATIONS, "GET", null, null).statusCode()).isEqualTo(401);
    }

    private String organization(String name, String type, String token) throws Exception {
        var response = send(ORGANIZATIONS, "POST", token, Map.of("name", name, "type", type));
        assertThat(response.statusCode()).isEqualTo(201);
        return json.readTree(response.body()).get("id").asText();
    }

    private String register(String username, String token, List<String> organizations) throws Exception {
        var data = new java.util.HashMap<>(registration(username));
        if (organizations != null) {
            data.put("organizationIds", organizations);
        }
        var response = send(USERS, "POST", token, data);
        assertThat(response.statusCode()).isEqualTo(201);
        return json.readTree(response.body()).get("id").asText();
    }

    private Map<String, Object> registration(String username) {
        return Map.of("username", username, "name", "Conta de teste", "email", username + "@example.test",
                "phone", "11912345678", "address", "Rua de teste", "password", "Teste8!A");
    }

    private String findRequest(JsonNode requests, String organizationId) {
        return matching(requests, item -> item.get("organization").get("id").asText().equals(organizationId))
                .get("id").asText();
    }

    private JsonNode matching(JsonNode items, java.util.function.Predicate<JsonNode> predicate) {
        return StreamSupport.stream(items.spliterator(), false).filter(predicate).findFirst().orElseThrow();
    }

    private String login(String username) throws Exception {
        fixtureVerification(username);
        var response = send("/api/auth/login", "POST", null, Map.of("username", username, "password", "Teste8!A"));
        assertThat(response.statusCode()).isEqualTo(200);
        return response.headers().firstValue("Authorization").orElseThrow();
    }

    private JsonNode get(String path, String token) throws Exception {
        var response = send(path, "GET", token, null);
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }

    private HttpResponse<String> send(String path, String method, String token, Object body) throws Exception {
        return client.send(request(path, method, token, body), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest request(String path, String method, String token, Object body) {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "application/json");
        if (token != null) {
            builder.header("Authorization", token);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json");
        }
        return builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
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

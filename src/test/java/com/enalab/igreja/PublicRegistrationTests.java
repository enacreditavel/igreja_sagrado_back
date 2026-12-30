package com.enalab.igreja;

import com.enalab.igreja.auth.domain.RegistrationChannel;
import com.enalab.igreja.auth.domain.RegistrationDelivery;
import com.enalab.igreja.auth.domain.RegistrationDeliveryUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {IgrejaApplication.class, PublicRegistrationTests.Deliveries.class}, properties = {
        "spring.datasource.url=jdbc:h2:mem:first_login;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.properties.hibernate.type.preferred_uuid_jdbc_type=BINARY",
        "igreja.auth.jwt.secret=dGVzdC1rZXktZm9yLWludGVncmF0aW9uLXRlc3RzLW9ubHk=",
        "igreja.auth.admin.username=creator",
        "igreja.auth.admin.password=Teste8!A",
        "igreja.auth.admin.email=creator@example.test",
        "igreja.registration.secret=dGVzdC1rZXktZm9yLWludGVncmF0aW9uLXRlc3RzLW9ubHk="
})
class PublicRegistrationTests {
    private static final String PUBLIC = "/api/auth/registration";
    private static final String LOGIN = "/api/auth/login";
    private static final String VERIFICATION = LOGIN + "/verification/";
    private static final String SESSION = "/api/auth/me";
    private static final String USERS = "/api/v1/users";
    private static final String ORGS = "/api/v1/organizations";
    private static final String MANAGE = ORGS + "/manage";
    private static final String REQUESTS = "/api/v1/membership-requests";
    private static final String LITURGY = "de3463be-4344-4b2c-9a06-c8680a431341";
    private static final String MUSIC = "de3463be-4344-4b2c-9a06-c8680a431342";
    private static final String PASSWORD = "Teste8!A";
    private static final String CREATOR = "c5617aba-a8ad-42c9-bb03-66e1e15f7ca1";

    @Autowired FakeDelivery delivery;
    @Autowired JdbcTemplate database;
    @LocalServerPort int port;
    private final HttpClient client = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void keepsFullProfileRequiredForPublicAndAdministrativeRegistration() throws Exception {
        var options = body(send(PUBLIC + "/options", "GET", null, null), 200);
        assertThat(options.get("profileDetailsRequired").asBoolean()).isTrue();
        var minimal = Map.of("username", "normal-minimal", "password", PASSWORD);
        assertError(send(PUBLIC, "POST", null, minimal), 400, "INVALID_INPUT");
        assertThat(send(USERS, "POST", creator(), minimal).statusCode()).isEqualTo(400);
    }

    @Test
    void publicAccountWaitsForPasswordAndEmailProofBeforeReleasingSessionAndRequests() throws Exception {
        var catalog = body(send(PUBLIC + "/organizations", "GET", null, null), 200);
        assertThat(catalog.get(0).size()).isEqualTo(3);
        String email = "first-email@example.test";
        var registration = send(PUBLIC, "POST", null,
                account("first-email", email, "(11) 91234-5678", List.of(LITURGY, MUSIC)));
        assertThat(body(registration, 201).get("state").asText()).isEqualTo("ACCOUNT_CREATED");
        assertThat(delivery.emailCodes.containsKey(email)).isFalse();
        assertThat(database.queryForObject("""
                SELECT count(*) FROM organization_memberships m
                JOIN users u ON u.id = m.user_id WHERE u.username = 'first-email'
                """, Integer.class)).isZero();
        var firstLogin = login("first-email");
        var challenge = body(firstLogin, 202);
        assertThat(firstLogin.headers().firstValue("Authorization")).isEmpty();
        assertThat(challenge.has("token")).isFalse();
        assertThat(challenge.get("channels").size()).isEqualTo(2);
        assertThat(delivery.emailCodes.containsKey(email)).isFalse();

        String id = challenge.get("attemptId").asText();
        var issued = body(send(VERIFICATION + id + "/send", "POST", null, Map.of("channel", "EMAIL")), 202);
        assertThat(issued.get("maskedDestination").asText()).doesNotContain(email);
        String code = delivery.emailCodes.get(email);
        String hash = database.queryForObject("SELECT code_hash FROM first_login_attempts WHERE attempt_id = ?",
                String.class, bytes(id));
        assertThat(hash != null && !hash.equals(code) && hash.length() == 64).isTrue();
        assertError(send(VERIFICATION + id + "/verify", "POST", null, Map.of("code", 123456)), 400, "INVALID_INPUT");

        var left = client.sendAsync(request(VERIFICATION + id + "/verify", "POST", null, Map.of("code", code)),
                HttpResponse.BodyHandlers.ofString());
        var right = client.sendAsync(request(VERIFICATION + id + "/verify", "POST", null, Map.of("code", code)),
                HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(left, right).join();
        assertThat(List.of(left.join().statusCode(), right.join().statusCode())).containsExactlyInAnyOrder(200, 409);
        var session = body(send(SESSION, "GET",
                authorization(left.join().statusCode() == 200 ? left.join() : right.join()), null), 200);
        assertThat(session.get("parishRole").asText()).isEqualTo("USER");
        assertThat(session.get("memberships").size()).isEqualTo(2);
        assertThat(session.get("memberships").toString()).contains("PENDING").doesNotContain("COORDINATOR");
        var stored = database.queryForList("SELECT channel FROM account_contact_verifications WHERE user_id = ?",
                String.class, bytes(session.get("id").asText()));
        assertThat(stored).containsExactly("EMAIL");
        assertThat(database.queryForObject("SELECT postal_code FROM account_addresses WHERE user_id = ?",
                String.class, bytes(session.get("id").asText()))).isEqualTo("01234567");
        assertThat(database.queryForObject("SELECT phone FROM users WHERE id = ?",
                String.class, bytes(session.get("id").asText()))).isEqualTo("+5511912345678");
        assertThat(login("first-email").statusCode()).isEqualTo(200);
    }

    @Test
    void acceptsPreviousPostalCodeFormatsAndRejectsMalformedBrazilianContacts() throws Exception {
        for (String cep : List.of("01234567", "01234-567")) {
            var data = new java.util.HashMap<>(account("compat-" + cep, "cep-" + cep + "@example.test",
                    "11912345678", List.of()));
            data.put("address", Map.of("postalCode", cep, "street", "Rua de Teste", "number", "S/N",
                    "neighborhood", "Bairro", "city", "São Paulo", "state", "SP"));
            assertThat(send(PUBLIC, "POST", null, data).statusCode()).isEqualTo(201);
        }
        var malformed = new java.util.HashMap<>(account("invalid-postal", "invalid-postal@example.test",
                "11912345678", List.of()));
        malformed.put("address", Map.of("postalCode", "01.234-56", "street", "Rua de Teste", "number", "12",
                "neighborhood", "Bairro", "city", "São Paulo", "state", "SP"));
        assertError(send(PUBLIC, "POST", null, malformed), 400, "INVALID_INPUT");
        assertError(send(PUBLIC, "POST", null, account("invalid-phone", "invalid-phone@example.test",
                "(11) 12345-6789", List.of())), 400, "INVALID_INPUT");
    }

    @Test
    void administrativeCreationRequestsMembershipImmediatelyAndSmsCompletesFirstLogin() throws Exception {
        String token = creator();
        var response = send(USERS, "POST", token,
                account("first-sms", "first-sms@example.test", "+55 (21) 99999-5678", List.of(MUSIC)));
        String userId = body(response, 201).get("id").asText();
        assertThat(delivery.smsSessions).doesNotContainKey("+5521999995678");
        assertThat(body(send(REQUESTS, "GET", token, null), 200).toString()).contains(userId, "PENDING");
        String attempt = body(login("first-sms"), 202).get("attemptId").asText();
        var challenge = body(send(VERIFICATION + attempt + "/send", "POST", null, Map.of("channel", "SMS")), 202);
        assertThat(challenge.get("maskedDestination").asText()).endsWith("5678").doesNotContain("2199999");
        assertError(send(VERIFICATION + attempt + "/resend", "POST", null, null), 429, "LIMIT_REACHED");
        assertError(send(VERIFICATION + attempt + "/verify", "POST", null, Map.of("code", "987654")), 400, "INVALID_CODE");
        assertThat(send(VERIFICATION + attempt + "/verify", "POST", null, Map.of("code", FakeDelivery.SMS_CODE))
                .statusCode()).isEqualTo(200);
        assertThat(database.queryForList("SELECT channel FROM account_contact_verifications WHERE user_id = ?",
                String.class, bytes(userId))).containsExactly("SMS");
        assertThat(delivery.emailCodes.containsKey("first-sms@example.test")).isFalse();
    }

    @Test
    void resendAndPasswordChangeInvalidateOldProofsWhileLegacySessionsKeepTheirOriginalAccess() throws Exception {
        String token = creator();
        String email = "resend-login@example.test";
        String id = createAdminUser("resend-login", email, "31912345678", token, List.of());
        String attempt = body(login("resend-login"), 202).get("attemptId").asText();
        var verify = VERIFICATION + attempt + "/verify";
        assertThat(send(VERIFICATION + attempt + "/send", "POST", null, Map.of("channel", "EMAIL")).statusCode())
                .isEqualTo(202);
        String firstCode = delivery.emailCodes.get(email);
        var past = Timestamp.from(Instant.now().minusSeconds(2));
        database.update("UPDATE first_login_attempts SET resend_available_at = ?, code_expires_at = ? WHERE user_id = ?",
                past, past, bytes(id));
        assertError(send(verify, "POST", null, Map.of("code", firstCode)), 410, "VERIFICATION_EXPIRED");
        assertThat(send(VERIFICATION + attempt + "/resend", "POST", null, null).statusCode()).isEqualTo(202);
        String secondCode = delivery.emailCodes.get(email);
        assertThat(!firstCode.equals(secondCode)).isTrue();
        assertError(send(verify, "POST", null, Map.of("code", firstCode)), 400, "INVALID_CODE");
        assertThat(send(USERS + "/" + id + "/password", "PUT", token, Map.of("password", "Alterada8!"))
                .statusCode()).isEqualTo(204);
        assertError(send(verify, "POST", null, Map.of("code", secondCode)), 409, "VERIFICATION_UNAVAILABLE");
        assertThat(login("resend-login").statusCode()).isEqualTo(401);

        String legacyId = createAdminUser("legacy-session", "legacy-session@example.test", "31987654321", token, List.of());
        var verified = verificationFixture("legacy-session");
        database.update("DELETE FROM account_contact_verifications WHERE user_id = ?", bytes(legacyId));
        assertThat(send(SESSION, "GET", verified, null).statusCode()).isEqualTo(200);
        assertThat(login("legacy-session").statusCode()).isEqualTo(202);
    }

    @Test
    void sharedContactCannotGrantAnotherAccountAndAnUnavailableContactCannotBypassLogin() throws Exception {
        String token = creator();
        String shared = "shared-first-login@example.test";
        createAdminUser("shared-owner", shared, "71912345678", token, List.of());
        String ownerToken = verificationFixture("shared-owner");
        String contender = createAdminUser("shared-contender", shared, "71987654321", token, List.of());
        var attempt = body(login("shared-contender"), 202).get("attemptId").asText();
        assertThat(send(VERIFICATION + attempt + "/send", "POST", null, Map.of("channel", "EMAIL")).statusCode())
                .isEqualTo(202);
        var denied = send(VERIFICATION + attempt + "/verify", "POST", null,
                Map.of("code", delivery.emailCodes.get(shared)));
        assertError(denied, 409, "VERIFICATION_UNAVAILABLE");
        assertThat(denied.headers().firstValue("Authorization")).isEmpty();
        assertThat(body(send(SESSION, "GET", ownerToken, null), 200).get("username").asText())
                .isEqualTo("shared-owner");
        assertThat(database.queryForList("SELECT channel FROM account_contact_verifications WHERE user_id = ?",
                String.class, bytes(contender))).isEmpty();

        String failed = createAdminUser("temporary-mail-failure", "unavailable@example.test", "71981119999", token,
                List.of());
        var failedAttempt = body(login("temporary-mail-failure"), 202).get("attemptId").asText();
        assertError(send(VERIFICATION + failedAttempt + "/send", "POST", null, Map.of("channel", "EMAIL")),
                503, "DELIVERY_UNAVAILABLE");
        database.update("UPDATE users SET email = ?, phone = NULL WHERE id = ?", "legacy-invalid", bytes(failed));
        assertError(login("temporary-mail-failure"), 409, "NO_VERIFICATION_CHANNEL");
        assertThat(send(SESSION, "GET", ownerToken, null).statusCode()).isEqualTo(200);
    }

    @Test
    void managesOrganizationsWithoutBreakingHistoryOrDelegatingCatalogPrivileges() throws Exception {
        String token = creator();
        String secretaryId = createAdminUser("catalog-secretary", "catalog-secretary@example.test", "41912345678",
                token, List.of());
        assertThat(send(USERS + "/" + secretaryId + "/parish-role", "PUT", token,
                Map.of("parishRole", "ADMIN")).statusCode()).isEqualTo(200);
        String secretary = verificationFixture("catalog-secretary");
        String movement = body(send(ORGS, "POST", secretary, Map.of("name", "Movimento Gestão", "type", "MOVEMENT")),
                201).get("id").asText();
        String choir = body(send(ORGS, "POST", token,
                Map.of("name", "Grupo de Teste", "type", "MUSIC_GROUP", "movementId", movement)), 201).get("id").asText();
        assertThat(send(MANAGE, "GET", secretary, null).statusCode()).isEqualTo(403);
        assertThat(body(send(MANAGE, "GET", token, null), 200).toString()).contains(movement, choir, MUSIC);
        assertThat(body(send(MANAGE + "?type=MOVEMENT", "GET", token, null), 200).toString())
                .contains(movement).doesNotContain(choir, MUSIC);
        assertThat(send(MANAGE + "/" + choir, "PUT", secretary, Map.of("name", "Alteração negada")).statusCode())
                .isEqualTo(403);
        var renamed = body(send(MANAGE + "/" + choir, "PUT", token,
                Map.of("name", "Coral Atualizado", "movementId", movement)), 200);
        assertThat(renamed.get("id").asText()).isEqualTo(choir);
        assertThat(renamed.get("musicMinistryId").asText()).isEqualTo(MUSIC);
        assertThat(send(MANAGE + "/" + MUSIC + "/state", "PUT", token, Map.of("active", false)).statusCode())
                .isEqualTo(409);
        assertThat(send(MANAGE + "/" + movement + "/state", "PUT", token, Map.of("active", false)).statusCode())
                .isEqualTo(409);
        String memberId = createAdminUser("historic-choir", "historic-choir@example.test", "41912349999", token,
                List.of(choir));
        assertThat(send(MANAGE + "/" + choir + "/state", "PUT", token, Map.of("active", false)).statusCode())
                .isEqualTo(200);
        assertThat(send(MANAGE + "/" + movement + "/state", "PUT", token, Map.of("active", false)).statusCode())
                .isEqualTo(200);
        assertThat(body(send(PUBLIC + "/organizations", "GET", null, null), 200).toString()).doesNotContain(choir);
        assertThat(body(send(MANAGE + "?type=MUSIC_GROUP&active=false", "GET", token, null), 200).toString())
                .contains(choir);
        assertThat(body(send(REQUESTS + "?organizationId=" + choir, "GET", token, null), 200).toString())
                .contains(choir, memberId, "PENDING");
        assertThat(send(MANAGE + "/" + choir + "/state", "PUT", token, Map.of("active", true)).statusCode())
                .isEqualTo(409);
        assertThat(send(MANAGE + "/" + movement + "/state", "PUT", token, Map.of("active", true)).statusCode())
                .isEqualTo(200);
        assertThat(send(MANAGE + "/" + choir + "/state", "PUT", token, Map.of("active", true)).statusCode())
                .isEqualTo(200);
        assertThat(body(send(PUBLIC + "/organizations", "GET", null, null), 200).toString()).contains(choir);
    }

    @Test
    void superuserDeletionRevokesSessionsAnonymizesAndPreservesIndependentHistory() throws Exception {
        String token = creator();
        String target = createAdminUser("delete-target", "delete-target@example.test", "51912345678", token,
                List.of(LITURGY, MUSIC));
        String secretary = createAdminUser("delete-secretary", "delete-secretary@example.test", "51987650000",
                token, List.of());
        String other = createAdminUser("delete-history", "delete-history@example.test", "51988887777", token,
                List.of(LITURGY));
        assertThat(send(USERS + "/" + secretary + "/parish-role", "PUT", token,
                Map.of("parishRole", "ADMIN")).statusCode()).isEqualTo(200);
        assertThat(send(USERS + "/" + target + "/parish-role", "PUT", token,
                Map.of("parishRole", "ADMIN")).statusCode()).isEqualTo(200);
        String targetToken = verificationFixture("delete-target");
        String secretaryToken = verificationFixture("delete-secretary");
        String userToken = verificationFixture("delete-history");
        String targetRequest = membershipFor(LITURGY, target, token);
        String targetPending = membershipFor(MUSIC, target, token);
        String historyRequest = membershipFor(LITURGY, other, token);
        assertThat(send(REQUESTS + "/" + targetRequest + "/approval", "PUT", token, null).statusCode()).isEqualTo(200);
        assertThat(send(REQUESTS + "/" + historyRequest + "/approval", "PUT", targetToken, null).statusCode())
                .isEqualTo(200);
        database.update("DELETE FROM account_contact_verifications WHERE user_id = ?", bytes(target));
        String attempt = body(login("delete-target"), 202).get("attemptId").asText();
        assertThat(send(VERIFICATION + attempt + "/send", "POST", null, Map.of("channel", "EMAIL")).statusCode())
                .isEqualTo(202);

        String url = USERS + "/" + target;
        var confirmation = Map.of("username", "delete-target", "password", PASSWORD);
        assertThat(send(url, "DELETE", secretaryToken, confirmation).statusCode()).isEqualTo(403);
        assertThat(send(url, "DELETE", userToken, confirmation).statusCode()).isEqualTo(403);
        assertError(send(url, "DELETE", token, Map.of("username", "desconhecido", "password", PASSWORD)), 400,
                "USERNAME_MISMATCH");
        assertError(send(url, "DELETE", token, Map.of("username", "delete-target", "password", "SenhaSemAcesso8")),
                403, "CONFIRMATION_FAILED");
        assertError(send(USERS + "/" + CREATOR, "DELETE", token, Map.of("username", "creator", "password", PASSWORD)),
                409, "SELF_DELETION");

        database.update("UPDATE users SET parish_role = 'SUPERUSER' WHERE id = ?", bytes(secretary));
        assertError(send(USERS + "/" + CREATOR, "DELETE", secretaryToken,
                Map.of("username", "creator", "password", PASSWORD)), 409, "PROTECTED_ACCOUNT");
        assertThat(send(url, "DELETE", token, confirmation).statusCode()).isEqualTo(204);
        assertError(send(url, "DELETE", token, confirmation), 404, "USER_NOT_FOUND");
        assertThat(send(SESSION, "GET", targetToken, null).statusCode()).isEqualTo(401);
        assertThat(login("delete-target").statusCode()).isEqualTo(401);
        assertError(send(VERIFICATION + attempt + "/verify", "POST", null,
                Map.of("code", delivery.emailCodes.get("delete-target@example.test"))), 404, "VERIFICATION_NOT_FOUND");
        assertThat(body(send(USERS, "GET", token, null), 200).toString()).doesNotContain("delete-target", target);
        assertThat(send(REQUESTS + "/" + targetPending, "GET", token, null).statusCode()).isEqualTo(404);
        var targetHistory = body(send(REQUESTS + "/" + targetRequest, "GET", token, null), 200);
        assertThat(targetHistory.get("active").asBoolean()).isFalse();
        assertThat(targetHistory.get("username").asText()).isEqualTo("Conta excluída");
        assertThat(body(send(REQUESTS + "/" + historyRequest, "GET", token, null), 200)
                .get("approvedBy").asText()).isEqualTo(target);
        assertThat(database.queryForObject("SELECT count(*) FROM account_addresses WHERE user_id = ?", Integer.class,
                bytes(target))).isZero();
    }

    private String membershipFor(String organizationId, String userId, String token) throws Exception {
        for (var item : body(send(REQUESTS + "?organizationId=" + organizationId, "GET", token, null), 200)) {
            if (item.get("userId").asText().equals(userId)) {
                return item.get("id").asText();
            }
        }
        throw new IllegalStateException("Pedido de teste não encontrado.");
    }

    private String creator() throws Exception {
        var response = login("creator");
        if (response.statusCode() == 200) {
            return authorization(response);
        }
        var required = body(response, 202);
        assertThat(required.get("channels").size()).isEqualTo(1);
        assertThat(required.get("channels").get(0).get("channel").asText()).isEqualTo("EMAIL");
        String attempt = required.get("attemptId").asText();
        body(send(VERIFICATION + attempt + "/send", "POST", null, Map.of("channel", "EMAIL")), 202);
        return authorization(send(VERIFICATION + attempt + "/verify", "POST", null,
                Map.of("code", delivery.emailCodes.get("creator@example.test"))));
    }

    @Test
    void independentlyVerifiesProfileContactsAndRevokesSessionsAfterPasswordChange() throws Exception {
        String admin = creator();
        String ownerId = createAdminUser("profile-owner", "profile-old@example.test", "31912340001", admin, List.of());
        createAdminUser("profile-other", "profile-other@example.test", "31912340002", admin, List.of());
        String owner = verificationFixture("profile-owner");
        String other = verificationFixture("profile-other");
        String profile = "/api/auth/me/profile";
        String changes = profile + "/contact-changes";
        String email = "profile-new@example.test";
        String phone = "+5531912340003";

        assertError(send(changes, "POST", owner, Map.of("channel", "EMAIL", "destination", email,
                "currentPassword", "WrongPass1")), 403, "INVALID_CREDENTIALS");
        assertError(send(changes, "POST", owner, Map.of("channel", "EMAIL", "destination", "profile-other@example.test",
                "currentPassword", PASSWORD)), 409, "CONTACT_UNAVAILABLE");
        var mail = body(send(changes, "POST", owner, Map.of("channel", "EMAIL", "destination", email,
                "currentPassword", PASSWORD)), 202).get("id").asText();
        var sms = body(send(changes, "POST", owner, Map.of("channel", "SMS", "destination", phone,
                "currentPassword", PASSWORD)), 202).get("id").asText();
        assertThat(body(send(profile, "GET", owner, null), 200).get("email").asText()).isEqualTo("profile-old@example.test");
        assertError(send(changes + "/" + mail + "/confirm", "POST", other,
                Map.of("code", delivery.emailCodes.get(email))), 404, "NOT_FOUND");
        assertError(send(changes + "/" + mail + "/resend", "POST", owner, null), 429, "LIMIT_REACHED");
        database.update("UPDATE profile_contact_changes SET resend_at = ? WHERE user_id = ? AND channel = 'EMAIL'",
                Timestamp.from(Instant.now().minusSeconds(1)), bytes(ownerId));
        String oldCode = delivery.emailCodes.get(email);
        body(send(changes + "/" + mail + "/resend", "POST", owner, null), 202);
        assertError(send(changes + "/" + mail + "/confirm", "POST", owner,
                Map.of("code", oldCode)), 409, "VERIFICATION_INVALID");
        var mailProfile = body(send(changes + "/" + mail + "/confirm", "POST", owner,
                Map.of("code", delivery.emailCodes.get(email))), 200);
        assertThat(mailProfile.get("email").asText()).isEqualTo(email);
        assertThat(mailProfile.get("phone").asText()).isEqualTo("+5531912340001");
        database.update("UPDATE profile_contact_changes SET expires_at = ? WHERE user_id = ? AND channel = 'SMS'",
                Timestamp.from(Instant.now().minusSeconds(1)), bytes(ownerId));
        assertError(send(changes + "/" + sms + "/confirm", "POST", owner,
                Map.of("code", FakeDelivery.SMS_CODE)), 410, "VERIFICATION_EXPIRED");
        database.update("UPDATE profile_contact_changes SET expires_at = ? WHERE user_id = ? AND channel = 'SMS'",
                Timestamp.from(Instant.now().plusSeconds(600)), bytes(ownerId));
        var smsProfile = body(send(changes + "/" + sms + "/confirm", "POST", owner,
                Map.of("code", FakeDelivery.SMS_CODE)), 200);
        assertThat(smsProfile.get("phone").asText()).isEqualTo(phone);
        assertError(send(changes + "/" + sms + "/confirm", "POST", owner,
                Map.of("code", FakeDelivery.SMS_CODE)), 404, "NOT_FOUND");
        var edited = body(send(profile, "PATCH", owner, Map.of("address", Map.of("postalCode", "01.234-567",
                "street", "Rua A", "number", "S/N", "neighborhood", "Bairro", "city", "São Paulo", "state", "SP"))), 200);
        assertThat(edited.get("structuredAddress").get("postalCode").asText()).isEqualTo("01234567");
        String pending = body(send(changes, "POST", owner, Map.of("channel", "EMAIL",
                "destination", "after-reset@example.test", "currentPassword", PASSWORD)), 202).get("id").asText();
        var changed = send(profile + "/password", "PUT", owner, Map.of("currentPassword", PASSWORD,
                "newPassword", "NovaSenhaTeste8!"));
        assertThat(changed.statusCode()).isEqualTo(204);
        assertThat(send(profile, "GET", owner, null).statusCode()).isEqualTo(401);
        assertThat(send(LOGIN, "POST", null, Map.of("username", "profile-owner", "password", PASSWORD)).statusCode())
                .isEqualTo(401);
        String nextSession = authorization(send(LOGIN, "POST", null,
                Map.of("username", "profile-owner", "password", "NovaSenhaTeste8!")));
        assertError(send(changes + "/" + pending + "/confirm", "POST", nextSession,
                Map.of("code", delivery.emailCodes.get("after-reset@example.test"))), 404, "NOT_FOUND");
    }

    private String createAdminUser(String user, String email, String phone, String token, List<String> organizations)
            throws Exception {
        return body(send(USERS, "POST", token, account(user, email, phone, organizations)), 201).get("id").asText();
    }

    private String verificationFixture(String username) throws Exception {
        database.update("""
                INSERT INTO account_contact_verifications (user_id, channel, destination, verified_at)
                SELECT id, 'EMAIL', email, CURRENT_TIMESTAMP FROM users WHERE username = ?
                """, username);
        return authorization(login(username));
    }

    private Map<String, Object> account(String username, String email, String phone, List<String> organizations) {
        return Map.of("name", "Conta de teste", "username", username, "password", PASSWORD, "email", email,
                "phone", phone, "organizationIds", organizations, "address",
                Map.of("postalCode", "01.234-567", "street", "Rua de Teste", "number", "S/N",
                        "neighborhood", "Bairro", "city", "São Paulo", "state", "SP"));
    }

    private HttpResponse<String> login(String username) throws Exception {
        return send(LOGIN, "POST", null, Map.of("username", username, "password", PASSWORD));
    }

    private String authorization(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(200);
        return response.headers().firstValue("Authorization").orElseThrow();
    }

    private JsonNode body(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).isEqualTo(status);
        return json.readTree(response.body());
    }

    private void assertError(HttpResponse<String> response, int status, String code) {
        assertThat(body(response, status).get("code").asText()).isEqualTo(code);
    }

    private byte[] bytes(String id) {
        var uuid = UUID.fromString(id);
        return ByteBuffer.allocate(16).putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits()).array();
    }

    private HttpResponse<String> send(String path, String method, String token, Object content) throws Exception {
        return client.send(request(path, method, token, content), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest request(String path, String method, String token, Object content) {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "application/json");
        if (token != null) {
            request.header("Authorization", token);
        }
        if (content != null) {
            request.header("Content-Type", "application/json");
        }
        return request.method(method, content == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(content))).build();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Deliveries {
        @Bean
        @Primary
        FakeDelivery delivery() {
            return new FakeDelivery();
        }
    }

    static class FakeDelivery implements RegistrationDelivery {
        private static final String SMS_CODE = "012345";
        private final Map<String, String> emailCodes = new ConcurrentHashMap<>();
        private final Map<String, String> smsSessions = new ConcurrentHashMap<>();

        @Override
        public boolean isAvailable(RegistrationChannel channel) {
            return true;
        }

        @Override
        public void sendEmail(String email, String code) {
            if (email.equals("unavailable@example.test")) {
                throw new RegistrationDeliveryUnavailableException();
            }
            emailCodes.put(email, code);
        }

        @Override
        public String sendSms(String phone) {
            return smsSessions.computeIfAbsent(phone, key -> "VE" + UUID.randomUUID().toString().replace("-", ""));
        }

        @Override
        public Verification verifySms(String sid, String phone, String code) {
            if (!sid.equals(smsSessions.get(phone))) {
                return Verification.EXPIRED;
            }
            return SMS_CODE.equals(code) ? Verification.APPROVED : Verification.INVALID;
        }
    }
}

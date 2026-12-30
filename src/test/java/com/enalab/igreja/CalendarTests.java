package com.enalab.igreja;

import com.enalab.igreja.calendar.application.CalendarTeams;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:calendar;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.properties.hibernate.type.preferred_uuid_jdbc_type=BINARY",
        "igreja.auth.jwt.secret=dGVzdC1rZXktZm9yLWludGVncmF0aW9uLXRlc3RzLW9ubHk=",
        "igreja.auth.admin.username=calendar-admin", "igreja.auth.admin.password=Teste8!A",
        "igreja.auth.admin.email=calendar-admin@example.test"
})
class CalendarTests {
    private static final String C = "/api/v1/calendar";
    private static final String LITURGY = "de3463be-4344-4b2c-9a06-c8680a431341";
    private static final String MUSIC = "de3463be-4344-4b2c-9a06-c8680a431342";
    private static final String EUCHARIST = "de3463be-4344-4b2c-9a06-c8680a431343";
    private static final String RANGE = "?from=2030-01-01T00:00:00Z&to=2030-02-01T00:00:00Z";
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired CalendarTeams reminders;
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void publishesRecurrencesAndSerializesCompetingApprovals() throws Exception {
        String admin = token("calendar-admin");
        var data = event("Série fixa", "2030-01-06T11:00:00Z", true);
        data.put("type", "MASS");
        data.put("recurrence", Map.of("until", "2030-01-20"));
        var occurrences = body(call("POST", C + "/events", admin, data), 201);
        assertThat(occurrences.size()).isEqualTo(3);
        assertThat(occurrences.get(0).get("requiredAreas").size()).isEqualTo(3);
        String first = id(occurrences.get(0)), second = id(occurrences.get(1)), third = id(occurrences.get(2));
        assertThat(body(call("GET", C + "/public/events" + RANGE, null, null), 200).toString()).doesNotContain(first);
        body(call("PUT", C + "/events/" + first + "/approval?scope=SERIES", admin, null), 200);
        var published = body(call("GET", C + "/public/events" + RANGE, null, null), 200);
        assertThat(published.toString()).contains(first, second, third).doesNotContain("teams", "attendance");
        body(call("PUT", C + "/events/" + second + "/cancellation", admin, null), 200);
        var edited = event("Ocorrência editada", "2030-01-20T13:00:00Z", true); edited.put("type", "MASS");
        body(call("PUT", C + "/events/" + third, admin, edited), 200);
        assertThat(body(call("GET", C + "/public/events" + RANGE, null, null), 200).toString())
                .contains(first, third, "Ocorrência editada").doesNotContain(second);

        String a = create(admin, event("Conflito A", "2030-01-24T16:00:00Z", true));
        String b = create(admin, event("Conflito B", "2030-01-24T16:30:00Z", true));
        var x = http.sendAsync(request("PUT", C + "/events/" + a + "/approval", admin, null), HttpResponse.BodyHandlers.ofString());
        var y = http.sendAsync(request("PUT", C + "/events/" + b + "/approval", admin, null), HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(x,y).join();
        assertThat(List.of(x.join().statusCode(), y.join().statusCode())).containsExactlyInAnyOrder(200,409);
        var conflict = x.join().statusCode() == 409 ? x.join() : y.join();
        assertThat(body(conflict, 409).get("code").asText()).isEqualTo("CHURCH_TIME_CONFLICT");
        String external = create(admin, event("Externo", "2030-01-06T11:30:00Z", false));
        var approved = body(call("PUT", C + "/events/" + external + "/approval", admin, null), 200);
        assertThat(approved.get(0).get("warnings").toString()).contains("\"massInvolved\":true");

        var revisedSeries = event("Série revisada", "2030-01-06T12:00:00Z", true);
        revisedSeries.put("type", "MASS");
        var seriesUpdate = body(call("PUT", C + "/events/" + first + "?scope=SERIES", admin, revisedSeries), 200);
        assertThat(seriesUpdate.size()).isEqualTo(2);
        assertThat(seriesUpdate.toString()).contains("2030-01-06T12:00:00Z", "2030-01-20T14:00:00Z")
                .doesNotContain(second);
        body(call("PUT", C + "/events/" + first + "/cancellation?scope=SERIES", admin, null), 200);
        assertThat(body(call("GET", C + "/public/events" + RANGE, null, null), 200).toString())
                .contains(external).doesNotContain(first, third);
    }

    @Test
    void appliesPrivateVisibilityHierarchyAndNotifications() throws Exception {
        String admin = token("calendar-admin");
        String movement = org(admin, "Movimento teste de privacidade", "MOVEMENT");
        String coordinator = user(admin, "calendar-coordinator-privacy");
        String secretary = user(admin, "calendar-secretary");
        body(call("PUT", "/api/v1/users/" + secretary + "/parish-role", admin, Map.of("parishRole","ADMIN")), 200);
        join(admin, coordinator, movement, "COORDINATOR");
        String organizerToken = token("calendar-coordinator-privacy"), secretaryToken = token("calendar-secretary");
        String unrelated = user(admin, "calendar-unrelated");
        String unrelatedToken = token("calendar-unrelated");
        var data = event("Encontro reservado", "2030-01-28T15:00:00Z", false);
        data.put("visibility", "PRIVATE"); data.put("organizationId", movement);
        String id = create(organizerToken, data);
        assertThat(call("PUT", C + "/events/" + id + "/approval", organizerToken,null).statusCode()).isEqualTo(403);
        body(call("PUT", C + "/events/" + id + "/approval", secretaryToken,null), 200);
        assertThat(call("GET", C + "/events/" + id, unrelatedToken,null).statusCode()).isEqualTo(404);
        assertThat(body(call("GET", C + "/public/events" + RANGE, null,null), 200).toString()).doesNotContain(id);
        assertThat(body(call("GET", C + "/notifications", admin,null), 200).toString())
                .contains("SECRETARY_APPROVED", secretary, id);
        assertThat(body(call("GET", C + "/notifications", organizerToken,null), 200).toString())
                .contains("ATTENDANCE_REQUESTED", id);
        body(call("PUT", C + "/events/" + id + "/attendance", organizerToken,Map.of("accepted",true)), 200);
        assertThat(call("PUT", C + "/events/" + id + "/attendance", unrelatedToken,Map.of("accepted",true)).statusCode()).isEqualTo(404);
        assertThat(call("PUT", C + "/events/" + id + "/attendance", organizerToken,
                Map.of("accepted",false)).statusCode()).isEqualTo(409);
        assertThat(body(call("GET", C + "/events/" + id + "/history", secretaryToken, null), 200).toString())
                .contains("APPROVED").doesNotContain("ATTENDANCE_RESPONDED");
        assertThat(body(call("GET", C + "/events/" + id + "/history", admin, null), 200).toString())
                .contains("ATTENDANCE_RESPONDED");

        String higher = create(admin, event("Evento do padre", "2030-01-29T15:00:00Z", true));
        assertThat(call("PUT", C + "/events/" + higher + "/cancellation", secretaryToken,null).statusCode()).isEqualTo(403);
        body(call("PUT", C + "/events/" + id + "/cancellation", organizerToken,null), 200);
        assertThat(body(call("GET", C + "/notifications", organizerToken,null), 200).toString())
                .contains("EVENT_CANCELLED", id);
    }

    @Test
    void enforcesMusicLeaderScopeAndHidesFullTeamsUntilConfirmed() throws Exception {
        String admin = token("calendar-admin");
        String choir = org(admin, "Coral de integração", "MUSIC_GROUP");
        String leader = user(admin, "calendar-band-leader");
        String reader = user(admin, "calendar-reader");
        String psalmist = user(admin, "calendar-psalmist");
        String musicCoordinator = user(admin, "calendar-music-coordinator");
        assertThat(join(admin, leader, choir, "COORDINATOR").get("role").asText()).isEqualTo("LEADER");
        join(admin, psalmist, choir, "MEMBER");
        join(admin, reader, LITURGY, "MEMBER");
        join(admin, musicCoordinator, MUSIC, "COORDINATOR");
        String leaderToken = token("calendar-band-leader"), psalmistToken = token("calendar-psalmist");
        String musicToken = token("calendar-music-coordinator"), readerToken = token("calendar-reader");
        var data = event("Formação com equipe", "2030-01-30T13:00:00Z", false);
        data.put("requiredAreas", List.of("LITURGY", "MUSIC"));
        data.put("responseDeadline", "2030-01-30T10:00:00Z");
        String id = create(admin, data);
        String path = C + "/events/" + id;
        assertThat(body(call("GET", C + "/events" + RANGE + "&status=PENDING", admin, null), 200).toString())
                .contains(id);
        var pending = body(call("GET", path, admin, null), 200);
        assertThat(pending.get("status").asText()).isEqualTo("PENDING");
        assertThat(pending.get("capabilities").get("canApprove").asBoolean()).isTrue();
        assertThat(pending.get("capabilities").get("canViewStatus").asBoolean()).isTrue();
        assertThat(pending.get("responseDeadline").isNull()).isTrue();
        assertThat(body(call("GET", path + "/edit", admin, null), 200)
                .get("responseDeadline").asText()).isEqualTo("2030-01-30T10:00:00Z");
        assertThat(call("GET", path, musicToken, null).statusCode()).isEqualTo(404);
        assertThat(pending.get("teams").isArray()).isTrue();
        assertThat(pending.get("teams").get(0).get("capabilities").get("canAssign").asBoolean()).isFalse();
        var approval = body(call("PUT", path + "/approval", admin, null), 200);
        assertThat(approval.isArray()).isTrue();
        var approved = body(call("GET", path, admin, null), 200);
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
        assertThat(approved.get("capabilities").path("canApprove").asBoolean(false)).isFalse();
        assertThat(approved.get("teams").get(0).get("capabilities").get("canAssign").asBoolean()).isTrue();
        assertThat(body(call("GET", C + "/notifications", musicToken, null), 200).toString())
                .contains("TEAM_REQUIRED_MUSIC", "2030-01-30T10:00:00Z", id);
        body(call("PUT", path + "/teams/MUSIC/delegation", musicToken,Map.of("organizationId",choir)), 200);
        assertThat(body(call("GET", C + "/notifications", leaderToken, null), 200).toString())
                .contains("TEAM_DELEGATED_MUSIC", "Formação com equipe", id);
        var leaderDetails = body(call("GET", path, leaderToken, null), 200);
        assertThat(leaderDetails.get("responseDeadline").asText()).isEqualTo("2030-01-30T10:00:00Z");
        assertThat(leaderDetails.get("capabilities").path("canViewStatus").asBoolean(false)).isFalse();
        assertThat(body(call("GET", path + "/teams/MUSIC/directory", leaderToken, null), 200).toString())
                .contains(psalmist).doesNotContain(reader, musicCoordinator);
        assertThat(call("PUT", path + "/teams/MUSIC/assignments", musicToken, names(reader, "PSALMIST"))
                .statusCode()).isEqualTo(400);
        assertThat(call("PUT", path + "/teams/LITURGY/assignments", leaderToken, names(reader,"READER")).statusCode())
                .isEqualTo(403);
        body(call("PUT", path + "/teams/MUSIC/assignments", leaderToken,names(psalmist,"PSALMIST")),200);
        body(call("PUT", path + "/teams/LITURGY/assignments", admin,names(reader,"READER")),200);
        assertThat(body(call("GET", C + "/events" + RANGE + "&participation=PENDING_INVITATIONS",
                psalmistToken, null), 200).toString()).contains(id);
        assertThat(body(call("GET",path,psalmistToken,null),200).get("teams").toString()).doesNotContain(reader);
        assertThat(call("PUT",path+"/teams/MUSIC/confirmation",leaderToken,null).statusCode()).isEqualTo(403);
        assertThat(call("PUT",path+"/teams/MUSIC/confirmation",musicToken,null).statusCode()).isEqualTo(409);
        body(call("PUT",path+"/teams/MUSIC/response",psalmistToken,Map.of("accepted",true)),200);
        assertThat(body(call("GET", C + "/events" + RANGE + "&participation=SERVING",
                psalmistToken, null), 200).toString()).contains(id);
        assertThat(body(call("GET", C + "/events" + RANGE + "&participation=PENDING_INVITATIONS",
                psalmistToken, null), 200).toString()).doesNotContain(id);
        var accepted = body(call("GET", path, psalmistToken, null), 200);
        assertThat(accepted.get("teams").get(0).get("capabilities").get("canRespond").asBoolean()).isFalse();
        assertThat(accepted.get("teams").get(0).get("assignments").get(0).get("response").asText()).isEqualTo("ACCEPTED");
        assertThat(accepted.get("responseDeadline").isNull()).isTrue();
        assertThat(call("PUT",path+"/teams/MUSIC/response",psalmistToken,Map.of("accepted",false)).statusCode()).isEqualTo(409);
        body(call("PUT", path + "/teams/MUSIC/assignments", musicToken, Map.of("assignments", List.of(
                Map.of("userId", psalmist, "role", "PSALMIST"), Map.of("userId", psalmist, "role", "SINGER")))), 200);
        var pendingAgain = body(call("GET", path, psalmistToken, null), 200).get("teams").get(0);
        assertThat(pendingAgain.get("capabilities").get("canRespond").asBoolean()).isTrue();
        var responded = body(call("PUT", path + "/teams/MUSIC/response", psalmistToken,
                Map.of("accepted", false)), 200).get("teams").get(0).get("assignments");
        assertThat(responded.get(0).get("response").asText()).isEqualTo("ACCEPTED");
        assertThat(responded.get(1).get("response").asText()).isEqualTo("DECLINED");
        body(call("PUT", path + "/teams/MUSIC/assignments", musicToken, names(psalmist, "PSALMIST")), 200);
        body(call("PUT",path+"/teams/MUSIC/confirmation",musicToken,null),200);
        assertThat(body(call("GET",path,psalmistToken,null),200).get("teams").toString()).doesNotContain(reader);
        body(call("PUT",path+"/teams/LITURGY/response",readerToken,Map.of("accepted",true)),200);
        body(call("PUT",path+"/teams/LITURGY/confirmation",admin,null),200);
        assertThat(body(call("GET",path,psalmistToken,null),200).get("teams").toString()).contains(reader, "CONFIRMED");
    }

    @Test
    void doesNotSendDuplicateInvitationsWhenAddingAnotherPersonAndNotifiesWhenAnAreaIsRemoved() throws Exception {
        String admin = token("calendar-admin");
        String first = user(admin, "calendar-invite-first");
        String second = user(admin, "calendar-invite-second");
        join(admin, first, LITURGY, "MEMBER");
        join(admin, second, LITURGY, "MEMBER");
        String firstToken = token("calendar-invite-first");
        var data = event("Equipe com substituições", "2030-01-27T15:00:00Z", false);
        data.put("requiredAreas", List.of("LITURGY"));
        String eventId = create(admin, data);
        String path = C + "/events/" + eventId;
        body(call("PUT", path + "/approval", admin, null), 200);
        body(call("PUT", path + "/teams/LITURGY/assignments", admin, names(first, "READER")), 200);
        body(call("PUT", path + "/teams/LITURGY/assignments", admin, Map.of("assignments", List.of(
                Map.of("userId", first, "role", "READER"),
                Map.of("userId", second, "role", "COMMENTARY_PRAYERS")))), 200);
        var notices = body(call("GET", C + "/notifications", firstToken, null), 200);
        var invitations = new ArrayList<JsonNode>();
        notices.forEach(item -> {
            if ("SERVICE_REQUESTED_LITURGY".equals(item.get("type").asText())) invitations.add(item);
        });
        assertThat(invitations).hasSize(1);
        data.put("requiredAreas", List.of());
        body(call("PUT", path, admin, data), 200);
        assertThat(body(call("GET", C + "/notifications", firstToken, null), 200).toString())
                .contains("SERVICE_REMOVED_LITURGY", eventId);
    }

    @Test
    void deliversPublicationPerOccurrenceAndKeepsPrivateAndMembershipNoticesScoped() throws Exception {
        String inbox = "/api/v1/notifications";
        String admin = token("calendar-admin");
        String movement = org(admin, "Movimento teste da central", "MOVEMENT");
        String member = user(admin, "calendar-inbox-member");
        String coordinator = user(admin, "calendar-inbox-coordinator");
        user(admin, "calendar-inbox-outsider");
        join(admin, member, movement, "MEMBER");
        join(admin, coordinator, movement, "COORDINATOR");
        String memberToken = token("calendar-inbox-member"), lead = token("calendar-inbox-coordinator");
        String outsider = token("calendar-inbox-outsider");
        var request = body(call("POST", "/api/v1/membership-requests", outsider,
                Map.of("organizationId", movement)), 201);
        assertThat(findNotices(body(call("GET", inbox, lead, null), 200), id(request), "MEMBERSHIP_REQUESTED"))
                .singleElement().satisfies(notice -> assertThat(notice.get("targetType").asText()).isEqualTo("MEMBERSHIP_REQUEST"));
        assertThat(findNotices(body(call("GET", inbox, outsider, null), 200), id(request), "MEMBERSHIP_REQUESTED")).isEmpty();
        assertThat(call("GET", inbox, null, null).statusCode()).isEqualTo(401);
        var leadCaps = body(call("GET", C + "/capabilities", lead, null), 200);
        assertThat(leadCaps.get("canManageSchedule").asBoolean()).isTrue();
        assertThat(leadCaps.get("canCreateEvent").asBoolean()).isTrue();
        var memberCaps = body(call("GET", C + "/capabilities", memberToken, null), 200);
        assertThat(memberCaps.get("canManageSchedule").asBoolean()).isFalse();
        assertThat(memberCaps.get("canCreateEvent").asBoolean()).isFalse();
        assertThat(call("POST", "/api/v1/membership-requests", outsider,
                Map.of("organizationId", movement)).statusCode()).isEqualTo(409);
        var savedRequestNotice = findNotices(body(call("GET", inbox, lead, null), 200),
                id(request), "MEMBERSHIP_REQUESTED").get(0);
        String requestRead = inbox + "/" + id(savedRequestNotice) + "/read";
        assertThat(call("PUT", requestRead, outsider, null).statusCode()).isEqualTo(404);
        assertThat(call("PUT", requestRead, lead, null).statusCode()).isEqualTo(204);
        assertThat(findNotices(body(call("GET", inbox, admin, null), 200), id(request), "MEMBERSHIP_REQUESTED")
                .get(0).get("readAt").isNull()).isTrue();

        var series = event("Série pública da central", "2030-02-03T15:00:00Z", false);
        series.put("recurrence", Map.of("until", "2030-02-10"));
        var occurrences = body(call("POST", C + "/events", admin, series), 201);
        String first = id(occurrences.get(0)), second = id(occurrences.get(1));
        assertThat(findNotices(body(call("GET", inbox, outsider, null), 200), first, "EVENT_PUBLISHED")).isEmpty();
        for (int attempt = 0; attempt < 2; attempt++) {
            body(call("PUT", C + "/events/" + first + "/approval?scope=SERIES", admin, null), 200);
        }
        for (String recipient : List.of(admin, memberToken, lead, outsider)) {
            var notices = body(call("GET", inbox, recipient, null), 200);
            assertThat(findNotices(notices, first, "EVENT_PUBLISHED")).hasSize(1);
            assertThat(findNotices(notices, second, "EVENT_PUBLISHED")).hasSize(1);
        }
        var publicNotice = findNotices(body(call("GET", inbox, outsider, null), 200), first, "EVENT_PUBLISHED").get(0);
        assertThat(publicNotice.get("readAt").isNull()).isTrue();
        String read = inbox + "/" + id(publicNotice) + "/read";
        assertThat(call("PUT", read, lead, null).statusCode()).isEqualTo(404);
        assertThat(call("PUT", read, outsider, null).statusCode()).isEqualTo(204);
        var readAt = findNotices(body(call("GET", inbox, outsider, null), 200), first, "EVENT_PUBLISHED")
                .get(0).get("readAt");
        assertThat(readAt.isTextual()).isTrue();
        assertThat(call("PUT", read, outsider, null).statusCode()).isEqualTo(204);
        assertThat(findNotices(body(call("GET", inbox, outsider, null), 200), first, "EVENT_PUBLISHED")
                .get(0).get("readAt")).isEqualTo(readAt);

        var privateEvent = event("Encontro restrito da central", "2030-02-17T15:00:00Z", false);
        privateEvent.put("visibility", "PRIVATE");
        privateEvent.put("organizationId", movement);
        String secret = create(admin, privateEvent);
        body(call("PUT", C + "/events/" + secret + "/approval", admin, null), 200);
        var memberNotices = body(call("GET", inbox, memberToken, null), 200);
        assertThat(findNotices(memberNotices, secret, "EVENT_PUBLISHED")).hasSize(1);
        assertThat(findNotices(memberNotices, secret, "ATTENDANCE_REQUESTED")).hasSize(1);
        assertThat(findNotices(body(call("GET", inbox, outsider, null), 200), secret, "EVENT_PUBLISHED")).isEmpty();
        assertThat(findNotices(body(call("GET", inbox, admin, null), 200), secret, "EVENT_PUBLISHED")).isEmpty();
        assertThat(body(call("GET", C + "/events?from=2030-02-01T00:00:00Z&to=2030-03-01T00:00:00Z"
                + "&participation=PENDING_INVITATIONS", memberToken, null), 200).toString()).contains(secret);

        privateEvent.put("startsAt", "2030-02-03T15:00:00Z");
        body(call("PUT", C + "/events/" + first, admin, privateEvent), 200);
        assertThat(call("GET", C + "/events/" + first, outsider, null).statusCode()).isEqualTo(404);
        var revoked = findNotices(body(call("GET", inbox, outsider, null), 200), first, "EVENT_PUBLISHED");
        assertThat(revoked).singleElement().satisfies(notice -> {
            assertThat(notice.get("accessible").asBoolean()).isFalse();
            assertThat(notice.get("title").isNull()).isTrue();
            assertThat(notice.get("actorName").isNull()).isTrue();
            assertThat(notice.get("responseDeadline").isNull()).isTrue();
            assertThat(notice.get("readAt")).isEqualTo(readAt);
        });
        assertThat(findNotices(body(call("GET", inbox, memberToken, null), 200), first, "EVENT_PUBLISHED")).hasSize(1);
    }

    @Test
    void updatesOnlyTheAuthenticatedUsersDisplayName() throws Exception {
        String admin = token("calendar-admin");
        user(admin, "calendar-profile");
        String self = token("calendar-profile");
        String path = "/api/auth/me/profile";
        assertThat(call("GET", path, null, null).statusCode()).isEqualTo(401);
        var old = body(call("GET", path, self, null), 200);
        assertThat(old.get("editableFields").get(0).asText()).isEqualTo("name");
        var updated = body(call("PATCH", path, self, Map.of("name", "Nome atualizado")), 200);
        assertThat(updated.get("name").asText()).isEqualTo("Nome atualizado");
        assertThat(updated.get("email")).isEqualTo(old.get("email"));
        assertThat(updated.has("parishRole")).isFalse();
        assertThat(body(call("GET", path, admin, null), 200).get("name").asText()).isNotEqualTo("Nome atualizado");
        assertThat(call("PATCH", path, self, Map.of("name", " ")).statusCode()).isEqualTo(400);
    }

    private List<JsonNode> findNotices(JsonNode inbox, String target, String type) {
        var matches = new ArrayList<JsonNode>();
        inbox.forEach(item -> {
            if (target.equals(item.get("targetId").asText()) && type.equals(item.get("type").asText())) matches.add(item);
        });
        return matches;
    }

    @Test
    void exposesOnlyApprovedActiveMinistryMembersForDirectAssignments() throws Exception {
        String admin = token("calendar-admin");
        String movement = org(admin, "Movimento Mãe Rainha de teste", "MOVEMENT");
        String outsider = user(admin, "calendar-movement-only");
        String minister = user(admin, "calendar-actual-minister");
        String coord = user(admin, "calendar-ministry-directory");
        join(admin, outsider, movement, "MEMBER");
        join(admin, minister, EUCHARIST, "MEMBER");
        join(admin, coord, EUCHARIST, "COORDINATOR");
        var data = event("Evento com Eucaristia", "2030-01-26T13:00:00Z", false);
        data.put("requiredAreas", List.of("EUCHARIST"));
        String path = C + "/events/" + create(admin, data);
        var scoped = path + "/teams/EUCHARIST/directory";
        String coordinator = token("calendar-ministry-directory");
        String outside = token("calendar-movement-only");
        assertThat(call("GET", scoped, coordinator, null).statusCode()).isEqualTo(404);
        body(call("PUT", path + "/approval", admin, null), 200);
        assertThat(call("GET", scoped, outside, null).statusCode()).isEqualTo(403);
        assertThat(body(call("GET", scoped + "?q=actual", coordinator, null), 200).toString())
                .contains(minister).doesNotContain(outsider, coord);
        assertThat(call("PUT", path + "/teams/EUCHARIST/assignments", coordinator,
                names(outsider, "EUCHARISTIC_MINISTER")).statusCode()).isEqualTo(400);
        body(call("PUT", path + "/teams/EUCHARIST/assignments", coordinator,
                names(minister, "EUCHARISTIC_MINISTER")), 200);
        String ministerToken = token("calendar-actual-minister");
        body(call("PUT", path + "/teams/EUCHARIST/response", ministerToken, Map.of("accepted", false)), 200);
        var view = body(call("GET", path, ministerToken, null), 200);
        assertThat(view.get("teams").get(0).get("capabilities").get("canRespond").asBoolean()).isFalse();
        assertThat(view.get("teams").get(0).get("assignments").get(0).get("response").asText()).isEqualTo("DECLINED");
        body(call("PUT", path + "/cancellation", admin, null), 200);
        assertThat(call("GET", path, ministerToken, null).statusCode()).isEqualTo(404);
        assertThat(call("GET", path, admin, null).statusCode()).isEqualTo(200);
    }

    @Test
    void warnsBeforeAttendanceAndSendsOneReminderPerDeadline() throws Exception {
        String admin = token("calendar-admin");
        String movement = org(admin,"Movimento de conflitos pessoais","MOVEMENT");
        String participant = user(admin,"calendar-attendee");
        String coordinator = user(admin,"calendar-liturgy-reminder");
        join(admin,participant,movement,"MEMBER");
        join(admin,coordinator,LITURGY,"COORDINATOR");
        String participantToken = token("calendar-attendee");
        String coordinatorToken = token("calendar-liturgy-reminder");

        var data = event("Primeira reunião", "2030-01-31T16:00:00Z", false);
        data.put("visibility","PRIVATE"); data.put("organizationId",movement);
        String first = create(admin,data);
        data.put("name","Segunda reunião");
        data.put("requiredAreas",List.of("LITURGY"));
        data.put("responseDeadline","2030-01-31T12:00:00Z");
        String second = create(admin,data);
        body(call("PUT", C+"/events/"+first+"/approval",admin,null),200);
        body(call("PUT", C+"/events/"+second+"/approval",admin,null),200);
        assertThat(body(call("GET", C+"/events/"+first+"/conflicts",participantToken,null),200).toString())
                .contains(second,"PERSONAL_OVERLAP");
        body(call("PUT", C+"/events/"+first+"/attendance",participantToken,
                Map.of("accepted",true,"acknowledgeConflict",true)),200);
        assertThat(body(call("GET",C+"/events/"+second+"/conflicts",participantToken,null),200).toString())
                .contains(first,"PERSONAL_OVERLAP");
        assertThat(body(call("PUT", C+"/events/"+second+"/attendance",participantToken,Map.of("accepted",true)),409)
                .get("code").asText()).isEqualTo("PERSONAL_TIME_CONFLICT");
        body(call("PUT", C+"/events/"+second+"/attendance",participantToken,
                Map.of("accepted",true,"acknowledgeConflict",true)),200);
        reminders.remind(Instant.parse("2030-01-30T16:00:00Z"));
        reminders.remind(Instant.parse("2030-01-30T16:10:00Z"));
        var notices = body(call("GET",C+"/notifications",coordinatorToken,null),200);
        var due = new ArrayList<JsonNode>();
        notices.forEach(item -> { if ("TEAM_DEADLINE_LITURGY".equals(item.get("type").asText())
                && second.equals(item.get("eventId").asText())) due.add(item); });
        assertThat(due).hasSize(1);
        data.put("location","Local alterado");
        body(call("PUT", C+"/events/"+second,admin,data),200);
        assertThat(body(call("GET",C+"/notifications",participantToken,null),200).toString())
                .contains(second,"EVENT_CHANGED");
    }

    @Test
    void migratesOnlyMusicalCoordinationToLeadership() throws Exception {
        String url = "jdbc:h2:mem:calendar_role_migration;MODE=MySQL";
        try (var connection = DriverManager.getConnection(url,"sa","");
             var sql = connection.createStatement()) {
            var dataSource = new SingleConnectionDataSource(connection, true);
            Flyway.configure().dataSource(dataSource).target("8").load().migrate();
            sql.executeUpdate("""
                    INSERT INTO users (id,username,password,email,name,created_at) VALUES
                    (X'00000000000000000000000000000001','legacy','x','legacy@example.test','Integrante',CURRENT_TIMESTAMP)
                    """);
            sql.executeUpdate("""
                    INSERT INTO organizations(id,name,type,music_ministry_id) VALUES
                    (X'00000000000000000000000000000022','Grupo legado','MUSIC_GROUP',
                     X'DE3463BE43444B2C9A06C8680A431342')
                    """);
            sql.executeUpdate("""
                    INSERT INTO organization_memberships(id,user_id,organization_id,status,role,requested_at,approved_at,approved_by)
                    VALUES
                    (X'00000000000000000000000000000011',X'00000000000000000000000000000001',
                     X'00000000000000000000000000000022','APPROVED','COORDINATOR',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,
                     X'00000000000000000000000000000001'),
                    (X'00000000000000000000000000000012',X'00000000000000000000000000000001',
                     X'DE3463BE43444B2C9A06C8680A431341','APPROVED','COORDINATOR',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,
                     X'00000000000000000000000000000001')
                    """);
            Flyway.configure().dataSource(dataSource).load().migrate();
            try (var rows=sql.executeQuery("""
                    SELECT m.role FROM organization_memberships m JOIN organizations o ON o.id=m.organization_id
                    ORDER BY o.type
                    """)) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("role")).isEqualTo("COORDINATOR");
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString("role")).isEqualTo("LEADER");
            }
        }
    }

    private Map<String,Object> names(String id, String role) {
        return Map.of("assignments", List.of(Map.of("userId", id, "role", role)));
    }
    private Map<String,Object> event(String name, String start, boolean church) {
        return new HashMap<>(Map.of("name", name, "type", "FORMATION", "startsAt", start, "durationMinutes",60,
                "location", "Local de teste", "churchBuilding",church, "visibility","PUBLIC"));
    }
    private String create(String token, Map<String,Object> data) throws Exception {
        return id(body(call("POST",C+"/events",token,data),201).get(0));
    }
    private String org(String token, String name, String type) throws Exception {
        return id(body(call("POST","/api/v1/organizations",token,Map.of("name",name,"type",type)),201));
    }
    private String user(String token, String name) throws Exception {
        return id(body(call("POST","/api/v1/users",token,Map.of("name",name,"username",name,"password","Teste8!A",
                "email",name+"@example.test","phone","11912345678","address","Rua 1")),201));
    }
    private JsonNode join(String admin, String user, String org, String role) throws Exception {
        String account = db.queryForObject("SELECT username FROM users WHERE id=?",String.class,bytes(user));
        String member = token(account);
        String request = id(body(call("POST","/api/v1/membership-requests",member,Map.of("organizationId",org)),201));
        body(call("PUT","/api/v1/membership-requests/"+request+"/approval",admin,null),200);
        return body(call("PUT","/api/v1/membership-requests/"+request+"/role",admin,Map.of("role",role)),200);
    }
    private String token(String user) throws Exception {
        db.update("""
                INSERT INTO account_contact_verifications (user_id, channel,destination,verified_at)
                SELECT id,'EMAIL',email,CURRENT_TIMESTAMP FROM users u WHERE username=?
                AND NOT EXISTS (SELECT 1 FROM account_contact_verifications v WHERE v.user_id=u.id)
                """, user);
        return "Bearer " + body(call("POST","/api/auth/login",null,Map.of("username",user,"password","Teste8!A")),200)
                .get("token").asText();
    }
    private static byte[] bytes(String id) {
        UUID value = UUID.fromString(id);
        return ByteBuffer.allocate(16).putLong(value.getMostSignificantBits()).putLong(value.getLeastSignificantBits()).array();
    }
    private static String id(JsonNode node) { return node.get("id").asText(); }
    private JsonNode body(HttpResponse<String> response, int expected) {
        assertThat(response.statusCode()).as("HTTP response for %s", response.uri()).isEqualTo(expected);
        return json.readTree(response.body());
    }
    private HttpResponse<String> call(String method,String path,String token,Object payload) throws Exception {
        return http.send(request(method,path,token,payload),HttpResponse.BodyHandlers.ofString());
    }
    private HttpRequest request(String method,String path,String token,Object payload) {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).timeout(Duration.ofSeconds(10))
                .header("Accept","application/json");
        if(token != null) builder.header("Authorization",token);
        if(payload != null) builder.header("Content-Type","application/json");
        return builder.method(method,payload == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build();
    }
}

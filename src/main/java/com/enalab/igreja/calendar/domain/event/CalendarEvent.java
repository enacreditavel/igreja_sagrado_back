package com.enalab.igreja.calendar.domain.event;

import lombok.Builder;
import java.time.Instant;
import java.util.*;

@Builder(toBuilder = true)
public record CalendarEvent(UUID id, UUID seriesId, String name, Type type, Instant startsAt, Instant endsAt,
        String location, boolean churchBuilding, Visibility visibility, Status status, UUID organizationId,
        UUID creatorId, int creatorRank, Instant responseDeadline, Host host, Transport transport,
        Map<Area, Team> teams, Map<UUID, Response> attendance, int revision) {

    public enum Type { MASS, ADORATION, FORMATION, OTHER }
    public enum Visibility { PUBLIC, PRIVATE }
    public enum Status { PENDING, APPROVED, CANCELLED }
    public enum Scope { OCCURRENCE, SERIES }
    public enum Response { PENDING, ACCEPTED, DECLINED }
    public enum Area {
        LITURGY("de3463be-4344-4b2c-9a06-c8680a431341"),
        MUSIC("de3463be-4344-4b2c-9a06-c8680a431342"),
        EUCHARIST("de3463be-4344-4b2c-9a06-c8680a431343");

        private final UUID ministry;
        Area(String ministry) { this.ministry = UUID.fromString(ministry); }
        public UUID ministry() { return ministry; }
    }
    public enum Role {
        READER(Area.LITURGY), COMMENTARY_PRAYERS(Area.LITURGY), PSALMIST(Area.MUSIC),
        SINGER(Area.MUSIC), INSTRUMENTALIST(Area.MUSIC), SOUND_OPERATOR(Area.MUSIC),
        EUCHARISTIC_MINISTER(Area.EUCHARIST);

        private final Area area;
        Role(Area area) { this.area = area; }
        public Area area() { return area; }
    }
    public enum TeamStatus { PENDING, ASSIGNED, CONFIRMED }

    public record Host(UUID userId, String guestName, String name) {}
    public record Transport(String driver, Instant departureAt, Instant returnAt) {}
    public record Assignment(UUID userId, Role role, String name, Response response) {}
    public record Team(UUID organizationId, List<Assignment> assignments, TeamStatus status) {
        public static Team empty() { return new Team(null, List.of(), TeamStatus.PENDING); }
        public UUID responsibleOrganization(Area area) {
            return organizationId == null ? area.ministry() : organizationId;
        }
    }
}

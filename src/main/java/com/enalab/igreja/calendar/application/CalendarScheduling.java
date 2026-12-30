package com.enalab.igreja.calendar.application;

import com.enalab.igreja.auth.CalendarDirectory;
import com.enalab.igreja.auth.CalendarDirectory.Actor;
import com.enalab.igreja.calendar.domain.communication.CalendarCommunications;
import com.enalab.igreja.calendar.domain.event.*;
import com.enalab.igreja.calendar.domain.exception.CalendarException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;
import static com.enalab.igreja.calendar.domain.event.CalendarEvent.*;
import static com.enalab.igreja.calendar.domain.exception.CalendarException.Code.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class CalendarScheduling {
    static final ZoneId ZONE = ZoneId.of("America/Maceio");
    private final CalendarRepository repository;
    private final CalendarCommunications communications;
    private final CalendarDirectory directory;
    private final CalendarViews views;

    public record HostInput(UUID userId, String guestName) {}
    public record Recurrence(LocalDate until) {}
    public record Input(String name, Type type, Instant startsAt, Instant endsAt, Long durationMinutes, String location,
            Boolean churchBuilding, Visibility visibility, UUID organizationId, Set<Area> requiredAreas,
            Instant responseDeadline, HostInput host, Transport transport, Recurrence recurrence) {}
    private record Timing(Instant start, Instant end, Instant deadline) {}

    public List<CalendarViews.EventView> create(Input input, Actor actor) {
        var timing = validate(input, actor);
        repository.lockScheduling();
        var host = host(input.host());
        var first = timing.start().atZone(ZONE);
        var recurrence = input.recurrence();
        if (recurrence != null && (recurrence.until() == null
                || recurrence.until().isBefore(first.toLocalDate())
                || recurrence.until().isAfter(first.toLocalDate().plusWeeks(103)))) invalid();
        UUID series = recurrence == null ? null : UUID.randomUUID();
        var result = new ArrayList<CalendarViews.EventView>();
        for (var date = first; recurrence == null || !date.toLocalDate().isAfter(recurrence.until()); date = date.plusWeeks(1)) {
            var start = date.toInstant();
            var event = CalendarEvent.builder().id(UUID.randomUUID()).seriesId(series).name(input.name().strip())
                    .type(input.type()).startsAt(start).endsAt(start.plus(Duration.between(timing.start(), timing.end())))
                    .location(input.location().strip()).churchBuilding(input.churchBuilding()).visibility(input.visibility())
                    .status(Status.PENDING).organizationId(input.organizationId()).creatorId(actor.id())
                    .creatorRank(CalendarAccess.rank(actor)).host(host).teams(teams(input, start, Map.of())).attendance(Map.of())
                    .transport(shiftTransport(input.transport(), Duration.between(timing.start(), start)))
                    .responseDeadline(shift(timing.deadline(), Duration.between(timing.start(), start))).build();
            var warnings = conflicts(event, actor, Set.of(), false);
            repository.save(event);
            audit(event, actor, "CREATED", dates(event));
            result.add(views.event(event, actor, warnings));
            if (recurrence == null) break;
        }
        return result;
    }

    public List<CalendarViews.EventView> edit(UUID id, Scope scope, Input input, Actor actor) {
        if (input.recurrence() != null) invalid();
        var timing = validate(input, actor);
        repository.lockScheduling();
        var anchor = find(id);
        var target = targets(anchor, scope);
        var host = host(input.host());
        var staged = new ArrayList<CalendarEvent>();
        var zoneShift = Duration.between(anchor.startsAt().atZone(ZONE).toLocalDateTime(),
                timing.start().atZone(ZONE).toLocalDateTime());
        for (var previous : target) {
            if (!CalendarAccess.edits(previous, actor)) throw new CalendarException(FORBIDDEN);
            if (previous.status() == Status.CANCELLED) throw new CalendarException(INVALID_STATE);
            var start = previous.id().equals(anchor.id()) ? timing.start()
                    : previous.startsAt().atZone(ZONE).toLocalDateTime().plus(zoneShift).atZone(ZONE).toInstant();
            var shift = Duration.between(timing.start(), start);
            boolean sameAudience = previous.visibility() == input.visibility()
                    && Objects.equals(previous.organizationId(), input.organizationId());
            var edited = previous.toBuilder().name(input.name().strip()).type(input.type()).startsAt(start)
                    .endsAt(start.plus(Duration.between(timing.start(), timing.end()))).location(input.location().strip())
                    .churchBuilding(input.churchBuilding()).visibility(input.visibility()).organizationId(input.organizationId())
                    .host(host).responseDeadline(shift(timing.deadline(), shift)).transport(shiftTransport(input.transport(), shift))
                    .teams(adjustedTeams(input, start, previous)).attendance(sameAudience ? previous.attendance() : Map.of())
                    .revision(previous.revision() + 1).build();
            if (!sameAudience && edited.status() == Status.APPROVED) edited = attendance(edited);
            staged.add(edited);
        }
        checkStaged(staged, actor);
        for (int i = 0; i < staged.size(); i++) {
            var event = staged.get(i);
            var previous = target.get(i);
            repository.save(event);
            audit(event, actor, "UPDATED", dates(previous) + " → " + dates(event));
            if (!previous.startsAt().equals(event.startsAt()) || !previous.endsAt().equals(event.endsAt())
                    || !previous.location().equals(event.location())) {
                notice(event, accepted(previous), "EVENT_CHANGED", key(event), actor);
            }
            if (event.status() == Status.APPROVED) {
                if (event.visibility() != previous.visibility()
                        || event.visibility() == Visibility.PRIVATE
                        && !Objects.equals(event.organizationId(), previous.organizationId())) {
                    publishNotice(event, actor);
                }
                var added = EnumSet.noneOf(Area.class);
                added.addAll(event.teams().keySet());
                added.removeAll(previous.teams().keySet());
                event.teams().forEach((area, team) -> {
                    var old = previous.teams().get(area);
                    if (old != null && old.status() == TeamStatus.CONFIRMED && team.status() != TeamStatus.CONFIRMED) added.add(area);
                });
                added.forEach(area -> teamNeeded(event, area, actor));
                var invited = new HashSet<>(event.attendance().keySet());
                invited.removeAll(previous.attendance().keySet());
                notice(event, invited, "ATTENDANCE_REQUESTED", key(event), actor);
                previous.teams().forEach((area, team) -> {
                    if (!event.teams().containsKey(area)) {
                        var removed = team.assignments().stream().map(Assignment::userId).distinct().toList();
                        notice(event, removed, "SERVICE_REMOVED_" + area, key(event), actor);
                    }
                });
            }
        }
        return result(staged, actor);
    }

    public List<CalendarViews.EventView> approve(UUID id, Scope scope, Actor actor) {
        if (!actor.manager()) throw new CalendarException(FORBIDDEN);
        repository.lockScheduling();
        var previous = targets(find(id), scope);
        var staged = previous.stream().map(event -> {
            if (event.status() == Status.CANCELLED) throw new CalendarException(INVALID_STATE);
            return event.status() == Status.APPROVED ? event
                    : attendance(event.toBuilder().status(Status.APPROVED).revision(event.revision() + 1).build());
        }).toList();
        checkStaged(staged, actor);
        for (int i = 0; i < staged.size(); i++) {
            var event = staged.get(i);
            if (previous.get(i).status() == Status.APPROVED) continue;
            repository.save(event);
            audit(event, actor, "APPROVED", null);
            publishNotice(event, actor);
            if (actor.secretary()) notice(event, directory.superusers(), "SECRETARY_APPROVED", key(event), actor);
            event.teams().keySet().forEach(area -> teamNeeded(event, area, actor));
            notice(event, event.attendance().keySet(), "ATTENDANCE_REQUESTED", key(event), actor);
        }
        return result(staged, actor);
    }

    public List<CalendarViews.EventView> cancel(UUID id, Scope scope, Actor actor) {
        repository.lockScheduling();
        var targets = targets(find(id), scope);
        if (targets.stream().anyMatch(event -> !CalendarAccess.edits(event, actor))) throw new CalendarException(FORBIDDEN);
        var result = new ArrayList<CalendarViews.EventView>();
        for (var event : targets) {
            if (event.status() != Status.CANCELLED) {
                var cancelled = event.toBuilder().status(Status.CANCELLED).revision(event.revision() + 1).build();
                repository.save(cancelled);
                audit(cancelled, actor, "CANCELLED", null);
                notice(cancelled, accepted(event), "EVENT_CANCELLED", key(cancelled), actor);
                event = cancelled;
            }
            result.add(views.event(event, actor, List.of()));
        }
        return result;
    }

    List<CalendarConflict> personal(CalendarEvent event, Actor actor) {
        if (event.status() != Status.APPROVED) return List.of();
        return repository.overlaps(event.startsAt(), event.endsAt()).stream().filter(other -> !other.id().equals(event.id())
                && other.status() == Status.APPROVED
                && (pendingOrAccepted(other.attendance().get(actor.id()))
                    || other.teams().values().stream().flatMap(team -> team.assignments().stream())
                    .anyMatch(member -> member.userId().equals(actor.id()) && pendingOrAccepted(member.response()))))
                .map(other -> warning(event, other, actor, "PERSONAL_OVERLAP")).toList();
    }

    private static boolean pendingOrAccepted(Response response) {
        return response == Response.PENDING || response == Response.ACCEPTED;
    }

    CalendarEvent find(UUID id) { return repository.find(id).orElseThrow(() -> new CalendarException(NOT_FOUND)); }

    List<CalendarConflict> warnings(CalendarEvent event, Actor actor) {
        if (event.status() == Status.CANCELLED) return List.of();
        return conflicts(event, actor, Set.of(event.id()), false);
    }

    private List<CalendarEvent> targets(CalendarEvent event, Scope scope) {
        if (scope == Scope.OCCURRENCE) return List.of(event);
        if (event.seriesId() == null) throw new CalendarException(INVALID_STATE);
        if (event.status() == Status.CANCELLED) throw new CalendarException(INVALID_STATE);
        return repository.series(event.seriesId()).stream().filter(item -> item.status() != Status.CANCELLED).toList();
    }

    private void checkStaged(List<CalendarEvent> items, Actor actor) {
        var ids = items.stream().map(CalendarEvent::id).collect(Collectors.toSet());
        for (var event : items) {
            if (event.status() != Status.APPROVED || !event.churchBuilding()) continue;
            var blocked = new ArrayList<>(conflicts(event, actor, ids, true));
            items.stream().filter(other -> !other.id().equals(event.id()) && other.status() == Status.APPROVED
                    && other.churchBuilding() && other.startsAt().isBefore(event.endsAt())
                    && other.endsAt().isAfter(event.startsAt()))
                    .map(other -> warning(event, other, actor, "OVERLAP")).forEach(blocked::add);
            if (!blocked.isEmpty()) throw new CalendarException(CHURCH_TIME_CONFLICT, blocked);
        }
    }

    private List<CalendarConflict> conflicts(CalendarEvent event, Actor actor, Set<UUID> excluded, boolean onlyChurch) {
        return repository.overlaps(event.startsAt(), event.endsAt()).stream().filter(other -> other.status() == Status.APPROVED
                && !excluded.contains(other.id()) && (!onlyChurch || other.churchBuilding()))
                .map(other -> warning(event, other, actor, "OVERLAP")).toList();
    }

    private CalendarConflict warning(CalendarEvent event, CalendarEvent other, Actor actor, String code) {
        boolean visible = CalendarAccess.visible(other, actor) && CalendarAccess.privateDetails(other, actor);
        return new CalendarConflict(code, event.type() == Type.MASS || visible && other.type() == Type.MASS,
                visible ? other.id() : null, visible ? other.name() : null,
                visible ? other.startsAt() : null, visible ? other.endsAt() : null);
    }

    private Timing validate(Input input, Actor actor) {
        if (input == null || !text(input.name(), 255) || !text(input.location(), 255) || input.type() == null
                || input.visibility() == null || input.churchBuilding() == null || input.startsAt() == null
                || (input.endsAt() == null) == (input.durationMinutes() == null)
                || input.requiredAreas() != null && input.requiredAreas().stream().anyMatch(Objects::isNull)) invalid();
        if (input.durationMinutes() != null && (input.durationMinutes() < 1 || input.durationMinutes() > 20160)) invalid();
        var end = input.endsAt() == null ? input.startsAt().plus(input.durationMinutes(), ChronoUnit.MINUTES) : input.endsAt();
        if (!end.isAfter(input.startsAt()) || Duration.between(input.startsAt(), end).compareTo(Duration.ofDays(14)) > 0
                || input.responseDeadline() != null && input.responseDeadline().isAfter(input.startsAt())) invalid();
        var group = input.organizationId() == null ? null : directory.organization(input.organizationId())
                .orElseThrow(() -> new CalendarException(INVALID_INPUT));
        if (input.visibility() == Visibility.PRIVATE && (group == null || !"MOVEMENT".equals(group.type()))) invalid();
        if (!actor.manager() && (group == null || "MUSIC_GROUP".equals(group.type()) || !actor.leads(group.id()))) {
            throw new CalendarException(FORBIDDEN);
        }
        var transport = input.transport();
        if (transport != null && (input.churchBuilding() || !text(transport.driver(), 255)
                || transport.departureAt() == null || transport.returnAt() == null
                || !transport.departureAt().isBefore(transport.returnAt())
                || transport.departureAt().isAfter(input.startsAt()) || transport.returnAt().isBefore(end))) invalid();
        return new Timing(input.startsAt(), end, input.responseDeadline());
    }

    private Host host(HostInput input) {
        if (input == null) return null;
        if (input.userId() != null && input.guestName() == null) {
            return directory.person(input.userId()).map(person -> new Host(person.id(), null, null))
                    .orElseThrow(() -> new CalendarException(INVALID_INPUT));
        }
        if (input.userId() == null && text(input.guestName(), 255)) {
            return new Host(null, input.guestName().strip(), input.guestName().strip());
        }
        throw new CalendarException(INVALID_INPUT);
    }

    private Map<Area,Team> teams(Input input, Instant start, Map<Area,Team> previous) {
        var areas = EnumSet.noneOf(Area.class);
        if (input.requiredAreas() != null) areas.addAll(input.requiredAreas());
        if (standardMass(input.type(), start)) areas.addAll(EnumSet.allOf(Area.class));
        var teams = new EnumMap<Area,Team>(Area.class);
        areas.forEach(area -> teams.put(area, previous.getOrDefault(area, Team.empty())));
        return teams;
    }

    private Map<Area,Team> adjustedTeams(Input input, Instant start, CalendarEvent previous) {
        var result = teams(input, start, previous.teams());
        if (!previous.startsAt().equals(start) || previous.type() != input.type()) {
            result.replaceAll((area, team) -> team.status() == TeamStatus.CONFIRMED
                    ? new Team(team.organizationId(), team.assignments(), TeamStatus.ASSIGNED) : team);
        }
        return result;
    }

    static boolean standardMass(Type type, Instant start) {
        var local = start.atZone(ZONE);
        return type == Type.MASS && (local.getDayOfWeek() == DayOfWeek.SUNDAY
                && (local.toLocalTime().equals(LocalTime.of(8,0)) || local.toLocalTime().equals(LocalTime.of(19,0)))
                || local.getDayOfWeek() == DayOfWeek.THURSDAY && local.toLocalTime().equals(LocalTime.of(19,0)));
    }

    private CalendarEvent attendance(CalendarEvent event) {
        if (event.visibility() != Visibility.PRIVATE) return event;
        var response = new HashMap<UUID,Response>();
        directory.members(event.organizationId(), false).forEach(id -> response.put(id, Response.PENDING));
        return event.toBuilder().attendance(response).build();
    }

    private Set<UUID> accepted(CalendarEvent event) {
        var ids = new HashSet<UUID>();
        event.attendance().forEach((id, response) -> { if (response == Response.ACCEPTED) ids.add(id); });
        event.teams().values().forEach(team -> team.assignments().forEach(assignment -> {
            if (assignment.response() == Response.ACCEPTED) ids.add(assignment.userId());
        }));
        return ids;
    }

    private List<CalendarViews.EventView> result(List<CalendarEvent> events, Actor actor) {
        return events.stream().map(event -> views.event(event, actor, warnings(event, actor))).toList();
    }

    private void teamNeeded(CalendarEvent event, Area area, Actor actor) {
        notice(event, directory.members(area.ministry(), true), "TEAM_REQUIRED_" + area, key(event), actor);
    }

    private void publishNotice(CalendarEvent event, Actor actor) {
        var recipients = event.visibility() == Visibility.PUBLIC
                ? directory.activeAccountIds() : directory.members(event.organizationId(), false);
        notice(event, recipients, "EVENT_PUBLISHED", "publication", actor);
    }
    private void notice(CalendarEvent event, Collection<UUID> recipients, String type, String key, Actor actor) {
        communications.notify(event.id(), recipients, type, key, actor.id(), actor.name());
    }
    private void audit(CalendarEvent event, Actor actor, String action, String detail) {
        communications.audit(event.id(), actor.id(), actor.name(), action, detail);
    }
    private static String dates(CalendarEvent event) { return event.startsAt() + " / " + event.endsAt() + " · " + event.location(); }
    private static String key(CalendarEvent event) { return Integer.toString(event.revision()); }
    private static boolean text(String value, int max) { return value != null && !value.isBlank() && value.length() <= max; }
    private static void invalid() { throw new CalendarException(INVALID_INPUT); }
    private static Instant shift(Instant time, Duration amount) { return time == null ? null : time.plus(amount); }
    private static Transport shiftTransport(Transport transport, Duration shift) {
        return transport == null ? null : new Transport(transport.driver(), transport.departureAt().plus(shift),
                transport.returnAt().plus(shift));
    }
}

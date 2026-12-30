package com.enalab.igreja.calendar.application;

import com.enalab.igreja.auth.CalendarDirectory;
import com.enalab.igreja.auth.CalendarDirectory.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.enalab.igreja.calendar.domain.event.CalendarEvent;
import com.enalab.igreja.calendar.domain.event.CalendarConflict;
import java.time.Instant;
import java.util.*;
import static com.enalab.igreja.calendar.domain.event.CalendarEvent.*;

@Component
@RequiredArgsConstructor
public final class CalendarViews {
    private final CalendarDirectory directory;
    public record PublicEvent(UUID id, String name, String location, Instant startsAt, Instant endsAt, String hostName) {}
    public record TeamView(Area area, UUID organizationId, TeamStatus status, List<Assignment> assignments,
                           Map<String,Boolean> capabilities) {}
    public record EventView(UUID id, UUID seriesId, String name, Type type, Instant startsAt, Instant endsAt,
            String location, String hostName, Host host, boolean churchBuilding, Visibility visibility, Status status,
            UUID organizationId, UUID creatorId, Instant responseDeadline, Transport transport,
            Set<Area> requiredAreas, List<TeamView> teams, Response attendance, Map<String,Boolean> capabilities,
            List<CalendarConflict> warnings) {}

    PublicEvent publicEvent(CalendarEvent event) {
        return new PublicEvent(event.id(), event.name(), event.location(), event.startsAt(), event.endsAt(), name(event));
    }

    EventView event(CalendarEvent event, Actor actor, List<CalendarConflict> warnings) {
        return event(event, actor, warnings, false);
    }

    EventView event(CalendarEvent event, Actor actor, List<CalendarConflict> warnings, boolean editing) {
        boolean full = CalendarAccess.privateDetails(event, actor);
        boolean formDetails = full || editing;
        var teams = new ArrayList<TeamView>();
        var capabilities = new LinkedHashMap<String,Boolean>();
        if (CalendarAccess.seesEventStatus(event, actor)) capabilities.put("canViewStatus", true);
        if (CalendarAccess.edits(event, actor) && event.status() != Status.CANCELLED) {
            capabilities.put("canEdit", true);
            capabilities.put("canCancel", true);
        }
        if (actor.manager() && event.status() == Status.PENDING) capabilities.put("canApprove", true);
        if (event.status() == Status.APPROVED && event.visibility() == Visibility.PRIVATE
                && actor.member(event.organizationId()) && event.attendance().get(actor.id()) == Response.PENDING) {
            capabilities.put("canRespondAttendance", true);
        }
        if (actor.manager() || CalendarAccess.organizer(event, actor)) capabilities.put("canViewHistory", true);
        if (full) event.teams().forEach((area, team) -> {
            boolean see = CalendarAccess.seesTeam(event, actor, area);
            var assignments = see ? team.assignments() : team.assignments().stream()
                    .filter(person -> person.userId().equals(actor.id())).toList();
            if (see || !assignments.isEmpty()) {
                boolean approved = event.status() == Status.APPROVED;
                boolean workshop = approved && CalendarAccess.teamWork(event, actor, area);
                boolean ministry = approved && CalendarAccess.ministry(actor, area);
                var actions = Map.of("canAssign", workshop, "canConfirm", ministry && team.status() != TeamStatus.CONFIRMED,
                        "canDelegate", ministry && area != Area.EUCHARIST,
                        "canRespond", approved && assignments.stream().anyMatch(p ->
                                p.userId().equals(actor.id()) && p.response() == Response.PENDING));
                teams.add(new TeamView(area, see ? team.organizationId() : null, team.status(), assignments.stream().map(this::namedAssignment).toList(), actions));
            }
        });
        return new EventView(event.id(), event.seriesId(), event.name(), event.type(), event.startsAt(), event.endsAt(),
                event.location(), name(event), formDetails ? event.host() : null, event.churchBuilding(), event.visibility(),
                event.status(), formDetails ? event.organizationId() : null, formDetails ? event.creatorId() : null,
                editing || CalendarAccess.seesTeamDeadline(event, actor) ? event.responseDeadline() : null,
                formDetails || actor.secretary() ? event.transport() : null,
                editing || full && !actor.secretary() ? Set.copyOf(event.teams().keySet()) : Set.of(), teams,
                full ? event.attendance().get(actor.id()) : null, Map.copyOf(capabilities), warnings);
    }

    private String name(CalendarEvent event) {
        if (event.host() == null) return null;
        return event.host().userId() == null ? event.host().guestName() : personName(event.host().userId());
    }

    private Assignment namedAssignment(Assignment assignment) {
        return new Assignment(assignment.userId(), assignment.role(), personName(assignment.userId()),
                assignment.response());
    }

    private String personName(UUID id) {
        return directory.person(id).map(CalendarDirectory.Person::name).orElse("Conta excluída");
    }
}

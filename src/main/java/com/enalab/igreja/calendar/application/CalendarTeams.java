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
import java.util.*;
import java.util.stream.Collectors;
import static com.enalab.igreja.calendar.domain.event.CalendarEvent.*;
import static com.enalab.igreja.calendar.domain.exception.CalendarException.Code.*;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class CalendarTeams {
    private final CalendarRepository repository;
    private final CalendarCommunications communications;
    private final CalendarScheduling scheduling;
    private final CalendarDirectory directory;
    private final CalendarViews views;

    public record Nomination(UUID userId, Role role) {}

    public CalendarViews.EventView delegate(UUID id, Area area, UUID organization, Actor actor) {
        var event = open(id, area, actor);
        if (!CalendarAccess.ministry(actor, area)) throw new CalendarException(FORBIDDEN);
        if (area == Area.EUCHARIST && organization != null) throw new CalendarException(INVALID_INPUT);
        if (organization != null && directory.organization(organization).filter(group ->
                "MOVEMENT".equals(group.type()) || area == Area.MUSIC && "MUSIC_GROUP".equals(group.type())).isEmpty()) {
            throw new CalendarException(INVALID_INPUT);
        }
        var current = event.teams().get(area);
        if (Objects.equals(organization, current.organizationId())) return view(event, actor);
        var updated = save(event, area, new Team(organization, List.of(), TeamStatus.PENDING), actor, "TEAM_DELEGATED");
        if (organization != null) notice(updated, directory.members(organization, true), "TEAM_DELEGATED_" + area, actor);
        notifyRemoved(updated, current.assignments(), Set.of(), area, actor);
        return view(updated, actor);
    }

    public CalendarViews.EventView assign(UUID id, Area area, List<Nomination> names, Actor actor) {
        var event = open(id, area, actor);
        if (!CalendarAccess.teamWork(event, actor, area)) throw new CalendarException(FORBIDDEN);
        if (names == null || names.size() > 50 || names.stream().anyMatch(Objects::isNull)
                || new HashSet<>(names).size() != names.size()) throw new CalendarException(INVALID_INPUT);
        var team = event.teams().get(area);
        var allowed = directory.members(team.responsibleOrganization(area), false);
        var responses = team.assignments().stream().collect(Collectors.toMap(
                assignment -> new Nomination(assignment.userId(), assignment.role()), Assignment::response));
        var assignments = new ArrayList<Assignment>();
        for (var name : names) {
            if (name.userId() == null || name.role() == null || name.role().area() != area
                    || !allowed.contains(name.userId())) throw new CalendarException(INVALID_INPUT);
            var person = directory.person(name.userId()).orElseThrow(() -> new CalendarException(INVALID_INPUT));
            var response = responses.getOrDefault(name, Response.PENDING);
            assignments.add(new Assignment(person.id(), name.role(), null, response));
        }
        if (new HashSet<>(assignments).equals(new HashSet<>(team.assignments()))) return view(event, actor);
        var updated = save(event, area, new Team(team.organizationId(), assignments,
                assignments.isEmpty() ? TeamStatus.PENDING : TeamStatus.ASSIGNED), actor, "TEAM_ASSIGNED");
        var ids = assignments.stream().map(Assignment::userId).collect(Collectors.toSet());
        var pending = names.stream().filter(nomination -> !responses.containsKey(nomination))
                .map(Nomination::userId).collect(Collectors.toSet());
        notice(updated, pending, "SERVICE_REQUESTED_" + area, actor);
        notifyRemoved(updated, team.assignments(), ids, area, actor);
        return view(updated, actor);
    }

    public CalendarViews.EventView confirm(UUID id, Area area, Actor actor) {
        var event = open(id, area, actor);
        if (!CalendarAccess.ministry(actor, area)) throw new CalendarException(FORBIDDEN);
        var team = event.teams().get(area);
        if (team.status() == TeamStatus.CONFIRMED) return view(event, actor);
        var eligible = directory.members(team.responsibleOrganization(area), false);
        if (team.assignments().isEmpty() || team.assignments().stream().anyMatch(person ->
                person.response() != Response.ACCEPTED || !eligible.contains(person.userId()))) {
            throw new CalendarException(TEAM_INCOMPLETE);
        }
        checkStandard(event, area, team.assignments());
        var updated = save(event, area, new Team(team.organizationId(), team.assignments(), TeamStatus.CONFIRMED),
                actor, "TEAM_CONFIRMED");
        if (updated.teams().values().stream().allMatch(value -> value.status() == TeamStatus.CONFIRMED)) {
            var people = updated.teams().values().stream().flatMap(value -> value.assignments().stream())
                    .map(Assignment::userId).collect(Collectors.toSet());
            notice(updated, people, "SCHEDULE_CONFIRMED", actor);
        }
        return view(updated, actor);
    }

    public CalendarViews.EventView service(UUID id, Area area, boolean accepted, boolean acknowledged, Actor actor) {
        var event = open(id, area, actor);
        var team = event.teams().get(area);
        var own = team.assignments().stream().filter(person -> person.userId().equals(actor.id())).toList();
        if (own.isEmpty()) throw new CalendarException(FORBIDDEN);
        Response response = accepted ? Response.ACCEPTED : Response.DECLINED;
        if (own.stream().noneMatch(person -> person.response() == Response.PENDING)) {
            if (own.stream().allMatch(person -> person.response() == response)) return view(event, actor);
            throw new CalendarException(INVALID_STATE);
        }
        checkPersonal(event, actor, accepted, acknowledged);
        var assignments = team.assignments().stream().map(person -> person.userId().equals(actor.id())
                && person.response() == Response.PENDING
                ? new Assignment(person.userId(), person.role(), person.name(), response) : person).toList();
        var updated = save(event, area, new Team(team.organizationId(), assignments, TeamStatus.ASSIGNED),
                actor, "SERVICE_RESPONDED");
        var recipients = new HashSet<>(directory.members(area.ministry(), true));
        if (team.organizationId() != null) recipients.addAll(directory.members(team.organizationId(), true));
        notice(updated, recipients, "SERVICE_RESPONDED_" + area, actor);
        return view(updated, actor);
    }

    public CalendarViews.EventView attendance(UUID id, boolean accepted, boolean acknowledged, Actor actor) {
        repository.lockScheduling();
        var event = scheduling.find(id);
        if (!CalendarAccess.visible(event, actor)) throw new CalendarException(NOT_FOUND);
        if (event.status() != Status.APPROVED) throw new CalendarException(INVALID_STATE);
        if (event.visibility() != Visibility.PRIVATE || !actor.member(event.organizationId())
                || !event.attendance().containsKey(actor.id())) throw new CalendarException(FORBIDDEN);
        Response response = accepted ? Response.ACCEPTED : Response.DECLINED;
        var recorded = event.attendance().get(actor.id());
        if (recorded == response) return view(event, actor);
        if (recorded != Response.PENDING) throw new CalendarException(INVALID_STATE);
        checkPersonal(event, actor, accepted, acknowledged);
        var attendees = new HashMap<>(event.attendance());
        attendees.put(actor.id(), response);
        var updated = event.toBuilder().attendance(attendees).revision(event.revision() + 1).build();
        repository.save(updated);
        communications.audit(id, actor.id(), actor.name(), "ATTENDANCE_RESPONDED", response.name());
        return view(updated, actor);
    }

    public void remind(Instant now) {
        repository.lockScheduling();
        for (var event : repository.reminders(now, now.plus(Duration.ofHours(24)))) {
            event.teams().forEach((area, team) -> {
                if (team.status() == TeamStatus.CONFIRMED) return;
                var recipients = new HashSet<>(directory.members(area.ministry(), true));
                if (team.organizationId() != null) recipients.addAll(directory.members(team.organizationId(), true));
                team.assignments().stream().filter(person -> person.response() == Response.PENDING)
                        .map(Assignment::userId).forEach(recipients::add);
                communications.notify(event.id(), recipients, "TEAM_DEADLINE_" + area,
                        event.responseDeadline().toString(), null, null);
            });
        }
    }

    private void checkStandard(CalendarEvent event, Area area, List<Assignment> assignments) {
        if (!CalendarScheduling.standardMass(event.type(), event.startsAt())) return;
        int people = (int) assignments.stream().map(Assignment::userId).distinct().count();
        var roles = assignments.stream().collect(Collectors.groupingBy(Assignment::role, Collectors.counting()));
        int readers = event.startsAt().atZone(CalendarScheduling.ZONE).getDayOfWeek() == DayOfWeek.THURSDAY ? 1 : 2;
        boolean valid = switch (area) {
            case LITURGY -> roles.getOrDefault(Role.READER, 0L) == readers
                    && roles.getOrDefault(Role.COMMENTARY_PRAYERS, 0L) == 1 && people == readers + 1;
            case MUSIC -> people >= 2 && people <= 6 && roles.getOrDefault(Role.PSALMIST, 0L) == 1;
            case EUCHARIST -> people == 2 && assignments.size() == 2;
        };
        if (!valid) throw new CalendarException(TEAM_INCOMPLETE);
    }

    private CalendarEvent open(UUID id, Area area, Actor actor) {
        repository.lockScheduling();
        var event = scheduling.find(id);
        if (!CalendarAccess.visible(event, actor)) throw new CalendarException(NOT_FOUND);
        if (event.status() != Status.APPROVED) throw new CalendarException(INVALID_STATE);
        if (!event.teams().containsKey(area)) throw new CalendarException(NOT_FOUND);
        return event;
    }

    private void checkPersonal(CalendarEvent event, Actor actor, boolean accepted, boolean acknowledged) {
        if (!accepted || acknowledged) return;
        var conflicts = scheduling.personal(event, actor);
        if (!conflicts.isEmpty()) throw new CalendarException(PERSONAL_TIME_CONFLICT, conflicts);
    }

    private CalendarEvent save(CalendarEvent event, Area area, Team team, Actor actor, String action) {
        var teams = new EnumMap<Area,Team>(Area.class);
        teams.putAll(event.teams());
        teams.put(area, team);
        var updated = event.toBuilder().teams(teams).revision(event.revision() + 1).build();
        repository.save(updated);
        communications.audit(event.id(), actor.id(), actor.name(), action, area.name());
        return updated;
    }
    private void notifyRemoved(CalendarEvent event, List<Assignment> old, Set<UUID> current, Area area, Actor actor) {
        var removed = old.stream().map(Assignment::userId).filter(user -> !current.contains(user)).collect(Collectors.toSet());
        notice(event, removed, "SERVICE_REMOVED_" + area, actor);
    }
    private void notice(CalendarEvent event, Collection<UUID> people, String type, Actor actor) {
        communications.notify(event.id(), people, type, Integer.toString(event.revision()), actor.id(), actor.name());
    }
    private CalendarViews.EventView view(CalendarEvent event, Actor actor) {
        return views.event(event, actor, scheduling.warnings(event, actor));
    }
}

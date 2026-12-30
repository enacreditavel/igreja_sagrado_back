package com.enalab.igreja.calendar.application;

import com.enalab.igreja.auth.CalendarDirectory;
import com.enalab.igreja.auth.CalendarDirectory.Actor;
import com.enalab.igreja.calendar.domain.communication.CalendarCommunications;
import com.enalab.igreja.calendar.domain.event.*;
import com.enalab.igreja.calendar.domain.exception.CalendarException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static com.enalab.igreja.calendar.domain.event.CalendarEvent.*;
import static com.enalab.igreja.calendar.domain.exception.CalendarException.Code.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CalendarQueries {
    public enum Participation { ALL, SERVING, PENDING_INVITATIONS }
    public enum TargetType { MEMBERSHIP_REQUEST, CALENDAR_EVENT }
    public record Capabilities(boolean canManageSchedule, boolean canCreateEvent) {}

    private final CalendarRepository repository;
    private final CalendarScheduling scheduling;
    private final CalendarCommunications communications;
    private final CalendarDirectory directory;
    private final CalendarViews views;

    public Capabilities capabilities(Actor actor) {
        boolean create = actor.manager();
        boolean manage = actor.superuser() || Arrays.stream(Area.values()).anyMatch(area -> actor.leads(area.ministry()));
        for (UUID id : actor.organizations().keySet()) {
            if (!actor.leads(id)) continue;
            var organization = directory.organization(id);
            if (organization.isEmpty()) continue;
            String type = organization.get().type();
            create |= !"MUSIC_GROUP".equals(type);
            manage |= "MOVEMENT".equals(type) || "MUSIC_GROUP".equals(type);
        }
        return new Capabilities(manage, create);
    }

    public List<CalendarViews.PublicEvent> publicEvents(Instant from, Instant to) {
        return range(from, to).stream().filter(event -> event.status() == Status.APPROVED
                && event.visibility() == Visibility.PUBLIC).map(views::publicEvent).toList();
    }
    public List<CalendarViews.EventView> events(Instant from, Instant to, Status status, Actor actor, boolean pending,
            Participation participation) {
        return range(from, to).stream().filter(event -> CalendarAccess.visible(event, actor)
                && (status == null || event.status() == status) && (!pending || awaiting(event, actor))
                && matchesParticipation(event, actor, participation))
                .map(event -> view(event, actor)).toList();
    }

    private boolean matchesParticipation(CalendarEvent event, Actor actor, Participation filter) {
        if (filter == Participation.ALL) return true;
        if (event.status() != Status.APPROVED) return false;
        boolean pending = filter == Participation.PENDING_INVITATIONS;
        if (pending && event.visibility() == Visibility.PRIVATE && actor.member(event.organizationId())
                && event.attendance().get(actor.id()) == Response.PENDING) return true;
        Response response = pending ? Response.PENDING : Response.ACCEPTED;
        return event.teams().values().stream().flatMap(team -> team.assignments().stream())
                .anyMatch(assignment -> assignment.userId().equals(actor.id()) && assignment.response() == response);
    }
    public CalendarViews.EventView event(UUID id, Actor actor) { return view(visible(id, actor), actor); }
    public CalendarViews.EventView editDetails(UUID id, Actor actor) {
        var event = visible(id, actor);
        if (!CalendarAccess.edits(event, actor) || event.status() == Status.CANCELLED) {
            throw new CalendarException(FORBIDDEN);
        }
        return views.event(event, actor, scheduling.warnings(event, actor), true);
    }

    public List<CalendarDirectory.Person> teamDirectory(UUID id, Area area, String query, Actor actor) {
        var event = visible(id, actor);
        var team = event.teams().get(area);
        if (team == null) throw new CalendarException(NOT_FOUND);
        if (event.status() != Status.APPROVED || !CalendarAccess.teamWork(event, actor, area)) {
            throw new CalendarException(FORBIDDEN);
        }
        return directory.searchMembers(team.responsibleOrganization(area), query);
    }
    public List<CalendarConflict> conflicts(UUID id, Actor actor) { return scheduling.personal(visible(id, actor), actor); }

    public record NoticeView(UUID id, UUID eventId, String eventName, String type, UUID actorId,
                             String actorName, Instant createdAt, Instant responseDeadline, boolean accessible) {}

    public record InboxNotice(UUID id, String type, TargetType targetType, UUID targetId, boolean accessible,
                              String title, Instant createdAt, Instant responseDeadline, String actorName, Instant readAt) {}

    public List<NoticeView> notifications(Actor actor) {
        var events = new HashMap<UUID, Optional<CalendarEvent>>();
        var actors = new HashMap<UUID, String>();
        return communications.notifications(actor.id()).stream().map(notice -> {
            var event = events.computeIfAbsent(notice.eventId(), repository::find);
            boolean accessible = event.filter(value -> CalendarAccess.visible(value, actor)).isPresent();
            var visibleEvent = event.filter(value ->
                    accessible && CalendarAccess.privateDetails(value, actor));
            Instant deadline = null;
            if (notice.type().startsWith("TEAM_REQUIRED_") || notice.type().startsWith("TEAM_DELEGATED_")
                    || notice.type().startsWith("TEAM_DEADLINE_") || notice.type().startsWith("SERVICE_REQUESTED_")) {
                deadline = visibleEvent.map(CalendarEvent::responseDeadline).orElse(null);
            }
            UUID author = visibleEvent.isPresent() ? notice.actorId() : null;
            return new NoticeView(notice.id(), notice.eventId(), visibleEvent.map(CalendarEvent::name).orElse(null),
                    notice.type(), author, author == null ? null : actors.computeIfAbsent(author, this::actorName),
                    notice.createdAt(), deadline, accessible);
        }).toList();
    }

    public List<InboxNotice> inbox(Actor actor) {
        var inbox = new ArrayList<InboxNotice>();
        var readTimes = communications.readTimes(actor.id());
        directory.membershipNotices(actor).forEach(notice -> inbox.add(new InboxNotice(notice.id(),
                "MEMBERSHIP_REQUESTED", TargetType.MEMBERSHIP_REQUEST, notice.requestId(), true,
                notice.organizationName(), notice.createdAt(), null, null, readTimes.get(notice.id()))));
        notifications(actor).forEach(notice -> inbox.add(new InboxNotice(notice.id(), notice.type(),
                TargetType.CALENDAR_EVENT, notice.eventId(), notice.accessible(), notice.eventName(),
                notice.createdAt(), notice.responseDeadline(), notice.actorName(), readTimes.get(notice.id()))));
        inbox.sort(Comparator.comparing(InboxNotice::createdAt).reversed().thenComparing(InboxNotice::id));
        return inbox;
    }

    @Transactional
    public void markRead(UUID id, Actor actor) {
        boolean delivered = communications.notifications(actor.id()).stream().anyMatch(notice -> notice.id().equals(id))
                || directory.membershipNotices(actor).stream().anyMatch(notice -> notice.id().equals(id));
        if (!delivered) throw new CalendarException(NOT_FOUND);
        communications.markRead(actor.id(), id);
    }

    public List<CalendarCommunications.History> history(UUID id, Actor actor) {
        var event = visible(id, actor);
        if (!(actor.manager() || CalendarAccess.organizer(event, actor))) throw new CalendarException(FORBIDDEN);
        var administrativeActions = Set.of("CREATED", "UPDATED", "APPROVED", "CANCELLED");
        return communications.history(id).stream()
                .filter(item -> !actor.secretary() || administrativeActions.contains(item.action()))
                .map(item -> new CalendarCommunications.History(item.id(),
                item.actorId(), actorName(item.actorId()), item.action(), item.changes(), item.createdAt())).toList();
    }

    private String actorName(UUID id) {
        return id == null ? null : directory.person(id).map(CalendarDirectory.Person::name).orElse("Conta excluída");
    }

    private boolean awaiting(CalendarEvent event, Actor actor) {
        return event.status() == Status.PENDING || event.status() == Status.APPROVED &&
                (event.attendance().get(actor.id()) == Response.PENDING || event.teams().entrySet().stream()
                    .anyMatch(entry -> entry.getValue().status() != TeamStatus.CONFIRMED &&
                        (CalendarAccess.teamWork(event, actor, entry.getKey()) || CalendarAccess.organizer(event, actor)
                            || entry.getValue().assignments().stream().anyMatch(person ->
                                person.userId().equals(actor.id()) && person.response() == Response.PENDING))));
    }

    private CalendarEvent visible(UUID id, Actor actor) {
        var event = scheduling.find(id);
        if (!CalendarAccess.visible(event, actor)) throw new CalendarException(NOT_FOUND);
        return event;
    }
    private CalendarViews.EventView view(CalendarEvent event, Actor actor) {
        return views.event(event, actor, scheduling.warnings(event, actor));
    }
    private List<CalendarEvent> range(Instant from, Instant to) {
        Instant start = from == null ? LocalDate.now(CalendarScheduling.ZONE)
                .atStartOfDay(CalendarScheduling.ZONE).toInstant() : from;
        Instant end = to == null ? start.plus(Duration.ofDays(31)) : to;
        if (!end.isAfter(start) || Duration.between(start, end).compareTo(Duration.ofDays(370)) > 0) {
            throw new CalendarException(INVALID_INPUT);
        }
        return repository.overlaps(start, end);
    }
}

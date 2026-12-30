package com.enalab.igreja.calendar.application;

import com.enalab.igreja.auth.CalendarDirectory.Actor;
import com.enalab.igreja.calendar.domain.event.CalendarEvent;
import static com.enalab.igreja.calendar.domain.event.CalendarEvent.*;

final class CalendarAccess {
    private CalendarAccess() {}
    static int rank(Actor actor) { return actor.superuser() ? 3 : actor.secretary() ? 2 : 1; }
    static boolean organizer(CalendarEvent event, Actor actor) {
        return actor.superuser() || event.creatorId().equals(actor.id()) || actor.leads(event.organizationId());
    }
    static boolean edits(CalendarEvent event, Actor actor) {
        return rank(actor) >= event.creatorRank()
                && (actor.manager() || event.creatorId().equals(actor.id()) && actor.leads(event.organizationId()));
    }
    static boolean ministry(Actor actor, Area area) { return actor.superuser() || actor.leads(area.ministry()); }
    static boolean teamWork(CalendarEvent event, Actor actor, Area area) {
        var team = event.teams().get(area);
        return team != null && (ministry(actor, area) || actor.leads(team.organizationId()));
    }
    static boolean assigned(CalendarEvent event, Actor actor) {
        return event.teams().values().stream().flatMap(team -> team.assignments().stream())
                .anyMatch(assigned -> assigned.userId().equals(actor.id()));
    }
    static boolean visible(CalendarEvent event, Actor actor) {
        if (seesEventStatus(event, actor)) return true;
        return event.status() == Status.APPROVED && (event.visibility() == Visibility.PUBLIC
                || actor.member(event.organizationId()) || assigned(event, actor)
                || event.teams().keySet().stream().anyMatch(area -> teamWork(event, actor, area)));
    }
    static boolean seesEventStatus(CalendarEvent event, Actor actor) {
        return actor.manager() || event.creatorId().equals(actor.id());
    }
    static boolean seesTeamDeadline(CalendarEvent event, Actor actor) {
        return event.teams().entrySet().stream().anyMatch(entry ->
                actor.leads(entry.getKey().ministry()) || actor.leads(entry.getValue().organizationId()));
    }
    static boolean privateDetails(CalendarEvent event, Actor actor) {
        return event.visibility() == Visibility.PUBLIC || actor.superuser()
                || actor.member(event.organizationId()) || !actor.secretary() && (organizer(event, actor)
                    || assigned(event, actor) || event.teams().keySet().stream().anyMatch(area -> teamWork(event, actor, area)));
    }
    static boolean seesTeam(CalendarEvent event, Actor actor, Area area) {
        return actor.superuser() || !actor.secretary() && organizer(event, actor) || teamWork(event, actor, area)
                || assigned(event, actor) && event.teams().values().stream().allMatch(t -> t.status() == TeamStatus.CONFIRMED);
    }
}

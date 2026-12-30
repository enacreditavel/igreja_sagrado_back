package com.enalab.igreja.calendar.infrastructure.api;

import com.enalab.igreja.auth.CalendarDirectory;
import com.enalab.igreja.auth.CalendarDirectory.Actor;
import com.enalab.igreja.calendar.application.*;
import com.enalab.igreja.calendar.domain.communication.CalendarCommunications;
import com.enalab.igreja.calendar.domain.event.CalendarConflict;
import com.enalab.igreja.calendar.domain.exception.CalendarException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.enalab.igreja.calendar.domain.event.CalendarEvent.*;

@RestController
@RequestMapping("/api/v1/calendar")
@RequiredArgsConstructor
class CalendarController {
    private final CalendarDirectory directory;
    private final CalendarScheduling scheduling;
    private final CalendarQueries queries;
    private final CalendarTeams teams;

    @GetMapping("/capabilities")
    ResponseEntity<CalendarQueries.Capabilities> capabilities(Principal user) {
        return ok(queries.capabilities(actor(user)));
    }

    @GetMapping("/public/events")
    ResponseEntity<List<CalendarViews.PublicEvent>> publicEvents(@RequestParam(required=false) Instant from,
            @RequestParam(required=false) Instant to) { return ok(queries.publicEvents(from, to)); }

    @GetMapping("/events")
    ResponseEntity<List<CalendarViews.EventView>> events(@RequestParam(required=false) Instant from,
            @RequestParam(required=false) Instant to, @RequestParam(required=false) Status status,
            @RequestParam(defaultValue="ALL") CalendarQueries.Participation participation, Principal user) {
        return ok(queries.events(from, to, status, actor(user), false, participation));
    }

    @GetMapping("/pending")
    ResponseEntity<List<CalendarViews.EventView>> pending(@RequestParam(required=false) Instant from,
            @RequestParam(required=false) Instant to, Principal user) {
        return ok(queries.events(from, to, null, actor(user), true, CalendarQueries.Participation.ALL));
    }

    @GetMapping("/events/{id}")
    ResponseEntity<CalendarViews.EventView> event(@PathVariable UUID id, Principal user) {
        return ok(queries.event(id, actor(user)));
    }

    @GetMapping("/events/{id}/edit")
    ResponseEntity<CalendarViews.EventView> editDetails(@PathVariable UUID id, Principal user) {
        return ok(queries.editDetails(id, actor(user)));
    }

    @GetMapping("/events/{id}/teams/{area}/directory")
    ResponseEntity<List<CalendarDirectory.Person>> teamDirectory(@PathVariable UUID id, @PathVariable Area area,
            @RequestParam(defaultValue = "") String q, Principal user) {
        return ok(queries.teamDirectory(id, area, q.strip(), actor(user)));
    }

    @GetMapping("/directory")
    ResponseEntity<List<CalendarDirectory.Person>> directory(@RequestParam(defaultValue="") String q, Principal user) {
        var actor = actor(user);
        if (!actor.manager() && actor.organizations().keySet().stream().noneMatch(actor::leads)) {
            throw new CalendarException(CalendarException.Code.FORBIDDEN);
        }
        return ok(directory.search(q.strip()));
    }

    @PostMapping("/events")
    ResponseEntity<List<CalendarViews.EventView>> create(@RequestBody CalendarScheduling.Input input, Principal user) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(scheduling.create(input, actor(user)));
    }

    @PutMapping("/events/{id}")
    ResponseEntity<List<CalendarViews.EventView>> edit(@PathVariable UUID id, @RequestParam(defaultValue="OCCURRENCE") Scope scope,
            @RequestBody CalendarScheduling.Input input, Principal user) {
        return ok(scheduling.edit(id, scope, input, actor(user)));
    }

    @PutMapping("/events/{id}/approval")
    ResponseEntity<List<CalendarViews.EventView>> approve(@PathVariable UUID id, @RequestParam(defaultValue="OCCURRENCE") Scope scope,
            Principal user) { return ok(scheduling.approve(id, scope, actor(user))); }

    @PutMapping("/events/{id}/cancellation")
    ResponseEntity<List<CalendarViews.EventView>> cancel(@PathVariable UUID id, @RequestParam(defaultValue="OCCURRENCE") Scope scope,
            Principal user) { return ok(scheduling.cancel(id, scope, actor(user))); }

    @PutMapping("/events/{id}/teams/{area}/delegation")
    ResponseEntity<CalendarViews.EventView> delegate(@PathVariable UUID id, @PathVariable Area area,
            @RequestBody Delegation request, Principal user) { return ok(teams.delegate(id, area, request.organizationId(), actor(user))); }

    @PutMapping("/events/{id}/teams/{area}/assignments")
    ResponseEntity<CalendarViews.EventView> assign(@PathVariable UUID id, @PathVariable Area area,
            @RequestBody Assignments request, Principal user) { return ok(teams.assign(id, area, request.assignments(), actor(user))); }

    @PutMapping("/events/{id}/teams/{area}/confirmation")
    ResponseEntity<CalendarViews.EventView> confirm(@PathVariable UUID id, @PathVariable Area area, Principal user) {
        return ok(teams.confirm(id, area, actor(user)));
    }

    @GetMapping("/events/{id}/conflicts")
    ResponseEntity<List<CalendarConflict>> conflicts(@PathVariable UUID id, Principal user) {
        return ok(queries.conflicts(id, actor(user)));
    }

    @PutMapping("/events/{id}/teams/{area}/response")
    ResponseEntity<CalendarViews.EventView> service(@PathVariable UUID id, @PathVariable Area area,
            @Valid @RequestBody Reply request, Principal user) {
        return ok(teams.service(id, area, request.accepted(), Boolean.TRUE.equals(request.acknowledgeConflict()), actor(user)));
    }

    @PutMapping("/events/{id}/attendance")
    ResponseEntity<CalendarViews.EventView> attend(@PathVariable UUID id, @Valid @RequestBody Reply request, Principal user) {
        return ok(teams.attendance(id, request.accepted(), Boolean.TRUE.equals(request.acknowledgeConflict()), actor(user)));
    }

    @GetMapping("/events/{id}/history")
    ResponseEntity<List<CalendarCommunications.History>> history(@PathVariable UUID id, Principal user) {
        return ok(queries.history(id, actor(user)));
    }

    @GetMapping("/notifications")
    ResponseEntity<List<CalendarQueries.NoticeView>> notifications(Principal user) { return ok(queries.notifications(actor(user))); }

    private Actor actor(Principal principal) {
        if (principal == null) throw new CalendarException(CalendarException.Code.FORBIDDEN);
        return directory.actor(principal.getName()).orElseThrow(() -> new CalendarException(CalendarException.Code.FORBIDDEN));
    }

    private static <T> ResponseEntity<T> ok(T value) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value); }
    record Delegation(UUID organizationId) {}
    record Assignments(List<CalendarTeams.Nomination> assignments) {}
    record Reply(@NotNull Boolean accepted, Boolean acknowledgeConflict) {}
}

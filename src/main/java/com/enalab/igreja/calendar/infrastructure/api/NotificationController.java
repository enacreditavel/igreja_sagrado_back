package com.enalab.igreja.calendar.infrastructure.api;

import com.enalab.igreja.auth.CalendarDirectory;
import com.enalab.igreja.calendar.application.CalendarQueries;
import com.enalab.igreja.calendar.domain.exception.CalendarException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
class NotificationController {
    private final CalendarDirectory directory;
    private final CalendarQueries queries;

    @GetMapping("/api/v1/notifications")
    ResponseEntity<List<CalendarQueries.InboxNotice>> inbox(Principal user) {
        var actor = directory.actor(user.getName())
                .orElseThrow(() -> new CalendarException(CalendarException.Code.FORBIDDEN));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(queries.inbox(actor));
    }

    @PutMapping("/api/v1/notifications/{id}/read")
    ResponseEntity<Void> read(@PathVariable UUID id, Principal user) {
        var actor = directory.actor(user.getName())
                .orElseThrow(() -> new CalendarException(CalendarException.Code.FORBIDDEN));
        queries.markRead(id, actor);
        return ResponseEntity.noContent().build();
    }
}

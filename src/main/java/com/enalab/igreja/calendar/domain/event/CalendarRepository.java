package com.enalab.igreja.calendar.domain.event;

import java.time.Instant;
import java.util.*;

public interface CalendarRepository {
    void lockScheduling();
    Optional<CalendarEvent> find(UUID id);
    List<CalendarEvent> series(UUID id);
    List<CalendarEvent> overlaps(Instant from, Instant to);
    List<CalendarEvent> reminders(Instant now, Instant until);
    void save(CalendarEvent event);
}

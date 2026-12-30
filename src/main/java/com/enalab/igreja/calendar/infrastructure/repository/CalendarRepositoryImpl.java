package com.enalab.igreja.calendar.infrastructure.repository;

import com.enalab.igreja.calendar.domain.event.CalendarEvent;
import com.enalab.igreja.calendar.domain.event.CalendarRepository;
import com.enalab.igreja.calendar.infrastructure.persistence.CalendarEventEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.*;

@Repository
@RequiredArgsConstructor
class CalendarRepositoryImpl implements CalendarRepository {
    private final CalendarEventCrudRepository events;
    private final JdbcTemplate jdbc;

    @Override public void lockScheduling() { jdbc.queryForObject("SELECT id FROM calendar_schedule_lock WHERE id = 1 FOR UPDATE", Integer.class); }
    @Override public Optional<CalendarEvent> find(UUID id) { return events.findById(id).map(CalendarEventEntity::toDomain); }
    @Override public List<CalendarEvent> series(UUID id) {
        return events.findBySeriesIdOrderByStartsAt(id).stream().map(CalendarEventEntity::toDomain).toList();
    }
    @Override public List<CalendarEvent> overlaps(Instant from, Instant to) {
        return events.overlaps(from, to).stream().map(CalendarEventEntity::toDomain).toList();
    }
    @Override public List<CalendarEvent> reminders(Instant now, Instant until) {
        return events.reminders(now, until).stream().map(CalendarEventEntity::toDomain).toList();
    }
    @Override public void save(CalendarEvent event) { events.saveAndFlush(CalendarEventEntity.from(event)); }
}

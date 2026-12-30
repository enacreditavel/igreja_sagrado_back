package com.enalab.igreja.calendar.infrastructure.repository;

import com.enalab.igreja.calendar.infrastructure.persistence.CalendarEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface CalendarEventCrudRepository extends JpaRepository<CalendarEventEntity, UUID> {
    List<CalendarEventEntity> findBySeriesIdOrderByStartsAt(UUID seriesId);

    @Query("select e from CalendarEventEntity e where e.startsAt < :end and e.endsAt > :start order by e.startsAt, e.id")
    List<CalendarEventEntity> overlaps(@Param("start") Instant start, @Param("end") Instant end);

    @Query("select e from CalendarEventEntity e where e.status = APPROVED and e.responseDeadline > :now and e.responseDeadline <= :until")
    List<CalendarEventEntity> reminders(@Param("now") Instant now, @Param("until") Instant until);
}

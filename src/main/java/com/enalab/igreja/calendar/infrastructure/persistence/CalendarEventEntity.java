package com.enalab.igreja.calendar.infrastructure.persistence;

import com.enalab.igreja.calendar.domain.event.CalendarEvent;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.json.JsonMapper;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "calendar_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CalendarEventEntity {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Id
    private UUID id;
    private UUID seriesId;
    @Column(nullable = false)
    private Instant startsAt;
    @Column(nullable = false)
    private Instant endsAt;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private CalendarEvent.Status status;
    private Instant responseDeadline;
    @JdbcTypeCode(SqlTypes.LONGVARCHAR)
    @Column(nullable = false, columnDefinition = "MEDIUMTEXT")
    private String eventData;

    public static CalendarEventEntity from(CalendarEvent event) {
        var entity = new CalendarEventEntity();
        entity.id = event.id();
        entity.seriesId = event.seriesId();
        entity.startsAt = event.startsAt();
        entity.endsAt = event.endsAt();
        entity.status = event.status();
        entity.responseDeadline = event.responseDeadline();
        entity.eventData = JSON.writeValueAsString(event);
        return entity;
    }

    public CalendarEvent toDomain() {
        return JSON.readValue(eventData, CalendarEvent.class);
    }
}

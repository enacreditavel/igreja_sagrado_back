package com.enalab.igreja.calendar.domain.event;

import java.time.Instant;
import java.util.UUID;

public record CalendarConflict(String code, boolean massInvolved, UUID eventId, String name,
                               Instant startsAt, Instant endsAt) {}

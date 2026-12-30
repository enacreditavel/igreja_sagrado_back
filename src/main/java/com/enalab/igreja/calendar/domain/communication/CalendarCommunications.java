package com.enalab.igreja.calendar.domain.communication;

import java.time.Instant;
import java.util.*;

public interface CalendarCommunications {
    void notify(UUID event, Collection<UUID> recipients, String type, String detailKey, UUID actor, String actorName);
    void audit(UUID event, UUID actor, String actorName, String action, String changes);
    List<Notice> notifications(UUID actor);
    Map<UUID, Instant> readTimes(UUID actor);
    void markRead(UUID actor, UUID notice);
    List<History> history(UUID event);

    record Notice(UUID id, UUID eventId, String type, UUID actorId, String actorName, Instant createdAt) {}
    record History(UUID id, UUID actorId, String actorName, String action, String changes, Instant createdAt) {}
}

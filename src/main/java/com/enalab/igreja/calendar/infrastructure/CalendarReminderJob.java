package com.enalab.igreja.calendar.infrastructure;

import com.enalab.igreja.calendar.application.CalendarTeams;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Instant;

@Component
@ConditionalOnWebApplication
@RequiredArgsConstructor
class CalendarReminderJob {
    private final CalendarTeams teams;

    @Scheduled(initialDelay = 60_000, fixedDelay = 900_000)
    void remind() { teams.remind(Instant.now()); }
}

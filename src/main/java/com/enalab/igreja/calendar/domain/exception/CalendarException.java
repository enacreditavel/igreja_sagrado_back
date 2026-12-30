package com.enalab.igreja.calendar.domain.exception;

import com.enalab.igreja.calendar.domain.event.CalendarConflict;
import java.util.List;

public class CalendarException extends RuntimeException {
    private final Code code;
    private final List<CalendarConflict> conflicts;

    public CalendarException(Code code) { this(code, List.of()); }
    public CalendarException(Code code, List<CalendarConflict> conflicts) {
        super(code.name());
        this.code = code;
        this.conflicts = List.copyOf(conflicts);
    }
    public Code code() { return code; }
    public List<CalendarConflict> conflicts() { return conflicts; }

    public enum Code { INVALID_INPUT, FORBIDDEN, NOT_FOUND, INVALID_STATE,
        CHURCH_TIME_CONFLICT, PERSONAL_TIME_CONFLICT, TEAM_INCOMPLETE }
}

package com.enalab.igreja.calendar.infrastructure.api;

import com.enalab.igreja.calendar.domain.event.CalendarConflict;
import com.enalab.igreja.calendar.domain.exception.CalendarException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.List;

@RestControllerAdvice(assignableTypes = {CalendarController.class, NotificationController.class})
class CalendarErrors {
    @ExceptionHandler(CalendarException.class)
    ResponseEntity<ErrorDto> error(CalendarException exception) {
        var status = switch (exception.code()) {
            case INVALID_INPUT -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            default -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ErrorDto(exception.code().name(), exception.conflicts()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorDto> invalid() { return error(new CalendarException(CalendarException.Code.INVALID_INPUT)); }
    record ErrorDto(String code, List<CalendarConflict> conflicts) {}
}

package com.enalab.igreja.auth.infrastructure.api;

import com.enalab.igreja.auth.application.FirstLoginProblem;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = {AuthController.class, FirstLoginController.class})
class FirstLoginErrors {
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<ErrorResponse> malformedRequest() {
        return error(new FirstLoginProblem(FirstLoginProblem.Code.INVALID_INPUT));
    }

    @ExceptionHandler(FirstLoginProblem.class)
    ResponseEntity<ErrorResponse> error(FirstLoginProblem problem) {
        var status = switch (problem.getCode()) {
            case INVALID_INPUT, INVALID_CODE -> HttpStatus.BAD_REQUEST;
            case VERIFICATION_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case NO_VERIFICATION_CHANNEL, VERIFICATION_UNAVAILABLE -> HttpStatus.CONFLICT;
            case VERIFICATION_EXPIRED -> HttpStatus.GONE;
            case LIMIT_REACHED -> HttpStatus.TOO_MANY_REQUESTS;
            case DELIVERY_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ErrorResponse(problem.getCode()));
    }

    record ErrorResponse(FirstLoginProblem.Code code) {}
}

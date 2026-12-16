package ru.mirea.parking;

import java.util.*;
import org.slf4j.*;
import org.springframework.http.*;
import org.springframework.web.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
class Errors {
    static Map<String, Object> body(int status, String message) {
        return Map.of("status", status, "code", HttpStatus.valueOf(status).name(),
                "message", message, "correlationId", Objects.toString(MDC.get("correlationId"), ""));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> handle(Exception exception) {
        int status = exception instanceof ErrorResponse error ? error.getStatusCode().value()
                : exception instanceof org.springframework.http.converter.HttpMessageNotReadableException
                || exception instanceof org.springframework.beans.TypeMismatchException ? 400 : 500;
        String message = exception instanceof ErrorResponse error ? error.getBody().getDetail() : null;
        if (status == 500) LoggerFactory.getLogger(Errors.class).error("Request failed", exception);
        var body = new LinkedHashMap<>(body(status, Objects.toString(message, HttpStatus.valueOf(status).getReasonPhrase())));
        if (exception instanceof MethodArgumentNotValidException validation) {
            body.put("fieldErrors", validation.getFieldErrors().stream()
                    .map(error -> Map.of("field", error.getField(), "message", Objects.toString(error.getDefaultMessage(), ""))).toList());
        }
        return ResponseEntity.status(status).body(body);
    }
}

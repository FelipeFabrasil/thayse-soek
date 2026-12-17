package com.sabrinadecker.scheduling.web;

import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fields.put(error.getField(), error.getDefaultMessage());
        }
        return ResponseEntity.badRequest()
                .body(Map.of(
                        "timestamp", Instant.now().toString(),
                        "status", 400,
                        "error", "Validation failed",
                        "fields", fields));
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Map<String, Object>> handleBadCredentials(BadCredentialsException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of(
                        "timestamp", Instant.now().toString(),
                        "status", 401,
                        "error", "Credenciais inválidas"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleStatus(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode())
                .body(Map.of(
                        "timestamp", Instant.now().toString(),
                        "status", ex.getStatusCode().value(),
                        "error", ex.getReason() == null ? ex.getStatusCode().toString() : ex.getReason()));
    }

    /**
     * Data-integrity failures must not fall through to {@code /error} (that path used to require
     * JWT and the SPA treated the resulting 401 as "session expired").
     *
     * <p>Unique violations and foreign-key (in-use) violations both become HTTP 409, but with
     * distinct messages — a catch-all "Já existe…" was incorrectly shown on DELETE of clients /
     * services still referenced by appointments.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, Object>> handleDataIntegrity(DataIntegrityViolationException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of(
                        "timestamp", Instant.now().toString(),
                        "status", 409,
                        "error", conflictMessage(ex)));
    }

    static String conflictMessage(DataIntegrityViolationException ex) {
        String details = exceptionText(ex).toLowerCase(Locale.ROOT);
        if (isForeignKeyViolation(details)) {
            return "Registro em uso e não pode ser excluído";
        }
        return "Já existe um registro com estes dados";
    }

    private static boolean isForeignKeyViolation(String details) {
        return details.contains("foreign key")
                || details.contains("referential integrity")
                || details.contains("23503")
                || details.contains("fk_")
                || details.contains("still referenced");
    }

    private static String exceptionText(Throwable ex) {
        StringBuilder sb = new StringBuilder();
        Throwable current = ex;
        while (current != null) {
            if (current.getMessage() != null) {
                sb.append(' ').append(current.getMessage());
            }
            current = current.getCause();
        }
        return sb.toString();
    }
}

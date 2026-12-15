package com.sabrinadecker.scheduling.web.dto;

import java.time.LocalDateTime;
import java.util.List;

public record ConflictCheckResponse(
        boolean conflict,
        LocalDateTime startsAt,
        LocalDateTime endsAt,
        int durationMinutes,
        String message,
        List<AppointmentResponse> overlapping) {

    public static ConflictCheckResponse clear(
            LocalDateTime startsAt, LocalDateTime endsAt, int durationMinutes) {
        return new ConflictCheckResponse(false, startsAt, endsAt, durationMinutes, null, List.of());
    }

    public static ConflictCheckResponse conflict(
            LocalDateTime startsAt,
            LocalDateTime endsAt,
            int durationMinutes,
            String message,
            List<AppointmentResponse> overlapping) {
        return new ConflictCheckResponse(
                true, startsAt, endsAt, durationMinutes, message, overlapping);
    }
}

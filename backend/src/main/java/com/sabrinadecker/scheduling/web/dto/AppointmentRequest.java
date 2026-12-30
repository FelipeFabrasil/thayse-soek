package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record AppointmentRequest(
        @NotNull Long clientId,
        @NotNull Long serviceId,
        @NotNull LocalDateTime startsAt,
        String notes,
        @Min(15) @Max(720) Integer durationMinutes) {

    /** Callers that omit duration keep the previous fallback (service suggestion, then 60 min). */
    public AppointmentRequest(Long clientId, Long serviceId, LocalDateTime startsAt, String notes) {
        this(clientId, serviceId, startsAt, notes, null);
    }
}

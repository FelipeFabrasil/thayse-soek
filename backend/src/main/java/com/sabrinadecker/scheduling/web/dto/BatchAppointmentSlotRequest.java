package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record BatchAppointmentSlotRequest(
        @NotNull Long serviceId,
        @NotNull LocalDateTime startsAt,
        String notes,
        @Min(15) @Max(720) Integer durationMinutes) {

    public BatchAppointmentSlotRequest(Long serviceId, LocalDateTime startsAt, String notes) {
        this(serviceId, startsAt, notes, null);
    }
}

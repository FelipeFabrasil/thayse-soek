package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record ConflictCheckRequest(
        @NotNull Long serviceId,
        @NotNull LocalDateTime startsAt,
        Long excludeId,
        @Min(15) @Max(720) Integer durationMinutes) {

    public ConflictCheckRequest(Long serviceId, LocalDateTime startsAt, Long excludeId) {
        this(serviceId, startsAt, excludeId, null);
    }
}

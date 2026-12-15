package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record ConflictCheckRequest(
        @NotNull Long serviceId,
        @NotNull LocalDateTime startsAt,
        Long excludeId) {}

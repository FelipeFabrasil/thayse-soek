package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record AppointmentRequest(
        @NotNull Long clientId,
        @NotNull Long serviceId,
        @NotNull LocalDateTime startsAt,
        String notes) {}

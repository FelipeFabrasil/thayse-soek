package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record BatchAppointmentSlotRequest(
        @NotNull Long serviceId, @NotNull LocalDateTime startsAt, String notes) {}

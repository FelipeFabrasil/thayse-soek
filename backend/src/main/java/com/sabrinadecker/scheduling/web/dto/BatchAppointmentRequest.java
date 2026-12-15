package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record BatchAppointmentRequest(
        @NotNull Long clientId,
        String notes,
        Boolean sendConfirmation,
        @NotEmpty @Valid List<BatchAppointmentSlotRequest> slots) {

    public boolean shouldSendConfirmation() {
        return sendConfirmation == null || sendConfirmation;
    }
}

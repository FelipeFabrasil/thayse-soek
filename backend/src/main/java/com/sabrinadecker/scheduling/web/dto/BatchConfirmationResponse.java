package com.sabrinadecker.scheduling.web.dto;

import java.util.List;

public record BatchConfirmationResponse(
        boolean sent,
        String mode,
        String message,
        String detail,
        List<Long> appointmentIds) {}

package com.sabrinadecker.scheduling.web.dto;

public record ReminderResponse(
        Long appointmentId,
        boolean sent,
        String mode,
        String message,
        String detail) {}

package com.sabrinadecker.scheduling.web.dto;

import com.sabrinadecker.scheduling.domain.Appointment;
import com.sabrinadecker.scheduling.domain.AppointmentStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;

public record AppointmentResponse(
        Long id,
        Long clientId,
        String clientName,
        String clientPhone,
        Long serviceId,
        String serviceName,
        LocalDateTime startsAt,
        LocalDateTime endsAt,
        Integer durationMinutes,
        AppointmentStatus status,
        String notes,
        Instant reminderSentAt) {

    public static AppointmentResponse from(Appointment appointment) {
        int duration =
                (int)
                        Duration.between(appointment.getStartsAt(), appointment.getEndsAt())
                                .toMinutes();
        return new AppointmentResponse(
                appointment.getId(),
                appointment.getClient().getId(),
                appointment.getClient().getName(),
                appointment.getClient().getPhone(),
                appointment.getService().getId(),
                appointment.getService().getName(),
                appointment.getStartsAt(),
                appointment.getEndsAt(),
                duration,
                appointment.getStatus(),
                appointment.getNotes(),
                appointment.getReminderSentAt());
    }
}

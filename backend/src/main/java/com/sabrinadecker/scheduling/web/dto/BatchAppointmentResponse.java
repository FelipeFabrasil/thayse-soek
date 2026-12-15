package com.sabrinadecker.scheduling.web.dto;

import java.util.List;

public record BatchAppointmentResponse(
        List<AppointmentResponse> appointments, BatchConfirmationResponse confirmation) {}

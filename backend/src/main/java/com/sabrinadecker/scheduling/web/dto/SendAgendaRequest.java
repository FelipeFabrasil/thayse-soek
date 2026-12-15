package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record SendAgendaRequest(@NotEmpty List<Long> appointmentIds) {}

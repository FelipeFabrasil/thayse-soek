package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

public record PersonalBlockRequest(
        @NotNull LocalDate date,
        Boolean allDay,
        LocalTime startTime,
        LocalTime endTime,
        @Size(max = 200) String reason) {}

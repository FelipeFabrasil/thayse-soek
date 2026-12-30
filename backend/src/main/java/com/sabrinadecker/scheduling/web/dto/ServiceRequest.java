package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;

public record ServiceRequest(
        @NotBlank String name,
        String description,
        @Min(15) @Max(720) Integer durationMinutes,
        BigDecimal price,
        Boolean active) {}

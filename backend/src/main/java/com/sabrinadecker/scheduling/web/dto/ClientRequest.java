package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotBlank;

public record ClientRequest(
        @NotBlank String name,
        @NotBlank String phone,
        String email,
        String notes) {}

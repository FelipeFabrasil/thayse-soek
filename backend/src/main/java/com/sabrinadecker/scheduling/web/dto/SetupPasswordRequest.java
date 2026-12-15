package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SetupPasswordRequest(
        @NotBlank String username,
        @NotBlank String inviteCode,
        @NotBlank @Size(min = 8, max = 72, message = "Senha deve ter entre 8 e 72 caracteres")
                String password) {}

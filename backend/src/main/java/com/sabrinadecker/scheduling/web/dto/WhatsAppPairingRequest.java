package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.constraints.NotBlank;

public record WhatsAppPairingRequest(
        @NotBlank(message = "Informe o número do WhatsApp") String phone,
        Boolean force) {

    /** {@code true} only when the owner explicitly asks for a new code. */
    public boolean forceRequested() {
        return Boolean.TRUE.equals(force);
    }
}

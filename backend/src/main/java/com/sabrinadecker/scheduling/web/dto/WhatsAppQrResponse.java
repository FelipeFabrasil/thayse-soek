package com.sabrinadecker.scheduling.web.dto;

public record WhatsAppQrResponse(
        boolean configured,
        boolean connected,
        String status,
        String state,
        String instance,
        String qrBase64,
        String pairingCode,
        String detail) {}

package com.sabrinadecker.scheduling.web.dto;

public record WhatsAppStatusResponse(
        boolean configured,
        boolean connected,
        String status,
        String state,
        String instance,
        String detail,
        String phone) {}

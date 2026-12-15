package com.sabrinadecker.scheduling.web.dto;

import com.sabrinadecker.scheduling.domain.Client;

public record ClientResponse(Long id, String name, String phone, String email, String notes) {

    public static ClientResponse from(Client client) {
        return new ClientResponse(
                client.getId(),
                client.getName(),
                client.getPhone(),
                client.getEmail(),
                client.getNotes());
    }
}

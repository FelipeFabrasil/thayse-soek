package com.sabrinadecker.scheduling.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record ClientImportRequest(@NotEmpty @Valid List<Contact> contacts) {

    public record Contact(@NotBlank String name, @NotBlank String phone) {}
}

package com.sabrinadecker.scheduling.web.dto;

import java.util.List;

public record ClientImportResponse(int created, int skipped, List<ClientResponse> clients) {}

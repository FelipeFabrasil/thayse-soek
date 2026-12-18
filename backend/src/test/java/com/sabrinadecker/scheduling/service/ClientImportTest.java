package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sabrinadecker.scheduling.web.dto.ClientImportRequest;
import com.sabrinadecker.scheduling.web.dto.ClientImportResponse;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ClientResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
class ClientImportTest {

    @Autowired
    private ClientService clientService;

    @Test
    void importSkipsDuplicatePhonesIncludingCountryCodeVariants() {
        ClientResponse existing =
                clientService.create(new ClientRequest("Existente", "11970001111", null, null));

        ClientImportResponse result =
                clientService.importFromWhatsApp(
                        new ClientImportRequest(
                                List.of(
                                        new ClientImportRequest.Contact("Existente 55", "5511970001111"),
                                        new ClientImportRequest.Contact("Nova", "11970002222"),
                                        new ClientImportRequest.Contact("Nova de novo", "5511970002222"))));

        assertThat(result.created()).isEqualTo(1);
        assertThat(result.skipped()).isEqualTo(2);
        assertThat(result.clients()).hasSize(1);
        assertThat(result.clients().get(0).name()).isEqualTo("Nova");
        assertThat(result.clients().get(0).phone()).isEqualTo("11970002222");

        assertThatThrownBy(
                        () ->
                                clientService.create(
                                        new ClientRequest("Dup", "5511970001111", null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Já existe cliente com este WhatsApp");

        clientService.delete(existing.id());
        clientService.delete(result.clients().get(0).id());
    }
}

package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sabrinadecker.scheduling.domain.Client;
import com.sabrinadecker.scheduling.repository.ClientRepository;
import com.sabrinadecker.scheduling.web.dto.WhatsAppContactResponse;
import com.sabrinadecker.scheduling.web.dto.WhatsAppQrResponse;
import com.sabrinadecker.scheduling.web.dto.WhatsAppStatusResponse;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.ConnectionSnapshot;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.ContactSnapshot;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.QrSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class WhatsAppConnectionServiceTest {

    @Mock
    private EvolutionWhatsAppClient whatsAppClient;

    @Mock
    private ClientRepository clientRepository;

    @InjectMocks
    private WhatsAppConnectionService service;

    @Test
    void statusMapsConnectedLabelAndPhone() {
        when(whatsAppClient.connectionState())
                .thenReturn(
                        new ConnectionSnapshot(
                                true, true, "open", "sabrina-decker", null, "5511987654321"));

        WhatsAppStatusResponse response = service.status();
        assertThat(response.connected()).isTrue();
        assertThat(response.status()).isEqualTo("conectado");
        assertThat(response.instance()).isEqualTo("sabrina-decker");
        assertThat(response.phone()).isEqualTo("5511987654321");
    }

    @Test
    void qrMapsDisconnectedPayload() {
        when(whatsAppClient.fetchQr(false))
                .thenReturn(
                        new QrSnapshot(
                                true,
                                "connecting",
                                "sabrina-decker",
                                "data:image/png;base64,qq",
                                null,
                                null));

        WhatsAppQrResponse response = service.qr();
        assertThat(response.connected()).isFalse();
        assertThat(response.status()).isEqualTo("desconectado");
        assertThat(response.qrBase64()).startsWith("data:image/png;base64,");
        verify(whatsAppClient).fetchQr(false);
    }

    @Test
    void qrForcePassesThroughToClient() {
        when(whatsAppClient.fetchQr(true))
                .thenReturn(
                        new QrSnapshot(
                                true,
                                "connecting",
                                "sabrina-decker",
                                "data:image/png;base64,force",
                                null,
                                null));

        WhatsAppQrResponse response = service.qr(true);
        assertThat(response.qrBase64()).contains("force");
        verify(whatsAppClient).fetchQr(true);
    }

    @Test
    void pairingCodeMapsEightCharCode() {
        when(whatsAppClient.fetchPairingCode("5511987654321", false))
                .thenReturn(
                        new QrSnapshot(
                                true, "connecting", "sabrina-decker", null, "WZYEH1YY", null));

        WhatsAppQrResponse response = service.pairingCode("11987654321");
        assertThat(response.pairingCode()).isEqualTo("WZYEH1YY");
        assertThat(response.connected()).isFalse();
        verify(whatsAppClient).fetchPairingCode("5511987654321", false);
    }

    @Test
    void pairingCodeReusesCachedCodeWithoutCallingEvolutionAgain() {
        when(whatsAppClient.fetchPairingCode("5511987654321", false))
                .thenReturn(
                        new QrSnapshot(
                                true, "connecting", "sabrina-decker", null, "CACHEOK1", null));

        WhatsAppQrResponse first = service.pairingCode("11987654321", false);
        WhatsAppQrResponse second = service.pairingCode("11987654321", false);

        assertThat(first.pairingCode()).isEqualTo("CACHEOK1");
        assertThat(second.pairingCode()).isEqualTo("CACHEOK1");
        verify(whatsAppClient, times(1)).fetchPairingCode("5511987654321", false);
    }

    @Test
    void pairingCodeForceBypassesCache() {
        when(whatsAppClient.fetchPairingCode(eq("5511987654321"), eq(false)))
                .thenReturn(
                        new QrSnapshot(
                                true, "connecting", "sabrina-decker", null, "FIRST001", null));
        when(whatsAppClient.fetchPairingCode(eq("5511987654321"), eq(true)))
                .thenReturn(
                        new QrSnapshot(
                                true, "connecting", "sabrina-decker", null, "SECOND02", null));

        WhatsAppQrResponse first = service.pairingCode("11987654321", false);
        WhatsAppQrResponse second = service.pairingCode("11987654321", true);

        assertThat(first.pairingCode()).isEqualTo("FIRST001");
        assertThat(second.pairingCode()).isEqualTo("SECOND02");
        verify(whatsAppClient).fetchPairingCode("5511987654321", false);
        verify(whatsAppClient).fetchPairingCode("5511987654321", true);
    }

    @Test
    void pairingCodeRejectsEmptyCodePayload() {
        when(whatsAppClient.fetchPairingCode(anyString(), eq(false)))
                .thenReturn(
                        new QrSnapshot(
                                true,
                                "connecting",
                                "sabrina-decker",
                                null,
                                null,
                                "Código ainda não disponível"));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> service.pairingCode("11987654321"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            var status = (ResponseStatusException) ex;
                            org.assertj.core.api.Assertions.assertThat(status.getStatusCode().value())
                                    .isEqualTo(422);
                            org.assertj.core.api.Assertions.assertThat(status.getReason())
                                    .contains("Código");
                        });
    }

    @Test
    void contactsMarksAlreadyRegisteredPhones() {
        Client existing = new Client();
        existing.setName("Maria");
        existing.setPhone("11987654321");
        when(whatsAppClient.findContacts())
                .thenReturn(
                        List.of(
                                new ContactSnapshot("Maria", "11987654321"),
                                new ContactSnapshot("João", "11999998888")));
        when(clientRepository.findAll()).thenReturn(List.of(existing));

        List<WhatsAppContactResponse> contacts = service.contacts();
        assertThat(contacts).hasSize(2);
        assertThat(contacts.get(0).alreadyClient()).isTrue();
        assertThat(contacts.get(0).phone()).isEqualTo("11987654321");
        assertThat(contacts.get(1).alreadyClient()).isFalse();
    }

    @Test
    void contactsWhenDisconnectedReturns503() {
        when(whatsAppClient.findContacts())
                .thenThrow(
                        new EvolutionWhatsAppClient.EvolutionClientException(
                                EvolutionWhatsAppClient.DISCONNECTED_DETAIL, null));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.contacts())
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            var status = (ResponseStatusException) ex;
                            org.assertj.core.api.Assertions.assertThat(status.getStatusCode().value())
                                    .isEqualTo(503);
                            org.assertj.core.api.Assertions.assertThat(status.getReason())
                                    .contains("desconectado");
                        });
    }
}

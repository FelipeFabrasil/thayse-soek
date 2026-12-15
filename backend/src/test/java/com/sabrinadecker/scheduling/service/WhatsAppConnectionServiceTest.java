package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sabrinadecker.scheduling.web.dto.WhatsAppQrResponse;
import com.sabrinadecker.scheduling.web.dto.WhatsAppStatusResponse;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.ConnectionSnapshot;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.QrSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WhatsAppConnectionServiceTest {

    @Mock
    private EvolutionWhatsAppClient whatsAppClient;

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
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            var status =
                                    (org.springframework.web.server.ResponseStatusException) ex;
                            org.assertj.core.api.Assertions.assertThat(status.getStatusCode().value())
                                    .isEqualTo(422);
                            org.assertj.core.api.Assertions.assertThat(status.getReason())
                                    .contains("Código");
                        });
    }
}

package com.sabrinadecker.scheduling.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class EvolutionWhatsAppClientTest {

    private EvolutionProperties properties;
    private RestClient.Builder builder;
    private MockRestServiceServer server;
    private EvolutionWhatsAppClient client;

    @BeforeEach
    void setUp() {
        properties = new EvolutionProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://evolution.test");
        properties.setApiKey("test-key");
        properties.setInstance("sabrina-decker");

        builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new EvolutionWhatsAppClient(properties, builder);
        client.pairingAttempts = 2;
        client.pairingRetryMs = 0;
        // Keep MockRestServiceServer's request factory (timeouts would overwrite it).
        client.applyHttpTimeouts = false;
    }

    @Test
    void connectionStateOpenMapsToConnected() {
        server.expect(requestTo("http://evolution.test/instance/connectionState/sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("apikey", "test-key"))
                .andRespond(
                        withSuccess(
                                "{\"instance\":{\"instanceName\":\"sabrina-decker\",\"state\":\"open\"}}",
                                MediaType.APPLICATION_JSON));
        server.expect(
                        requestTo(
                                "http://evolution.test/instance/fetchInstances?instanceName=sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "[{\"ownerJid\":\"5511987654321:12@s.whatsapp.net\"}]",
                                MediaType.APPLICATION_JSON));

        EvolutionWhatsAppClient.ConnectionSnapshot snapshot = client.connectionState();
        assertThat(snapshot.connected()).isTrue();
        assertThat(snapshot.statusLabel()).isEqualTo("conectado");
        assertThat(snapshot.phone()).isEqualTo("5511987654321");
        server.verify();
    }

    @Test
    void fetchQrWithoutForceLeavesOpenSessionAlone() {
        // Open gate must be a single connectionState call — no fetchInstances (phone) round-trip.
        server.expect(requestTo("http://evolution.test/instance/connectionState/sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"instance\":{\"instanceName\":\"sabrina-decker\",\"state\":\"open\"}}",
                                MediaType.APPLICATION_JSON));

        EvolutionWhatsAppClient.QrSnapshot qr = client.fetchQr(false);
        assertThat(qr.state()).isEqualTo("open");
        assertThat(qr.detail()).contains("já conectado");
        assertThat(qr.qrBase64()).isNull();
        server.verify();
    }

    @Test
    void fetchPairingCodeWithoutForceLeavesOpenSessionAlone() {
        server.expect(requestTo("http://evolution.test/instance/connectionState/sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"instance\":{\"instanceName\":\"sabrina-decker\",\"state\":\"open\"}}",
                                MediaType.APPLICATION_JSON));

        EvolutionWhatsAppClient.QrSnapshot qr = client.fetchPairingCode("11987654321", false);
        assertThat(qr.state()).isEqualTo("open");
        assertThat(qr.pairingCode()).isNull();
        server.verify();
    }

    @Test
    void isOpenStateAcceptsConnectedAlias() {
        assertThat(EvolutionWhatsAppClient.isOpenState("open")).isTrue();
        assertThat(EvolutionWhatsAppClient.isOpenState("CONNECTED")).isTrue();
        assertThat(EvolutionWhatsAppClient.isOpenState("close")).isFalse();
    }

    @Test
    void extractOwnerPhoneFromJid() {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode row = mapper.createObjectNode();
        row.put("ownerJid", "5511999887766:1@s.whatsapp.net");
        assertThat(EvolutionWhatsAppClient.extractOwnerPhone(mapper.createArrayNode().add(row)))
                .isEqualTo("5511999887766");
    }

    @Test
    void extractOwnerPhonePrefersOwnerJidOverCreateNumber() {
        // Evolution: number = pairing create input; ownerJid = live Baileys account.
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode row = mapper.createObjectNode();
        row.put("ownerJid", "554198617621@s.whatsapp.net");
        row.put("number", "5541996047556");
        row.put("profileName", "Tata");
        ArrayNode list = mapper.createArrayNode().add(row);
        assertThat(EvolutionWhatsAppClient.extractOwnerPhone(list)).isEqualTo("554198617621");
        assertThat(EvolutionWhatsAppClient.extractCreateNumber(list)).isEqualTo("5541996047556");
    }

    @Test
    void extractOwnerPhonePrefersNestedOwnerJidOverRootNumber() {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode row = mapper.createObjectNode();
        row.put("number", "5541996047556");
        ObjectNode instance = row.putObject("instance");
        instance.put("ownerJid", "554198617621:12@s.whatsapp.net");
        assertThat(EvolutionWhatsAppClient.extractOwnerPhone(mapper.createArrayNode().add(row)))
                .isEqualTo("554198617621");
    }

    @Test
    void sendTextBlockedWhenDisconnected() {
        server.expect(requestTo("http://evolution.test/instance/connectionState/sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"instance\":{\"instanceName\":\"sabrina-decker\",\"state\":\"close\"}}",
                                MediaType.APPLICATION_JSON));

        EvolutionWhatsAppClient.SendResult result = client.sendText("11999998888", "oi");
        assertThat(result.sent()).isFalse();
        assertThat(result.mode()).isEqualTo("disconnected");
        server.verify();
    }

    @Test
    void fetchQrReturnsBase64FromConnect() {
        expectStateClose();
        expectStateClose(); // connect() re-checks state
        server.expect(requestTo("http://evolution.test/instance/connect/sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"pairingCode\":\"ABCD1234\",\"base64\":\"data:image/png;base64,aaa\",\"count\":1}",
                                MediaType.APPLICATION_JSON));

        EvolutionWhatsAppClient.QrSnapshot qr = client.fetchQr();
        assertThat(qr.qrBase64()).isEqualTo("data:image/png;base64,aaa");
        assertThat(qr.pairingCode()).isEqualTo("ABCD1234");
        server.verify();
    }

    @Test
    void fetchPairingCodeDeletesAndRecreatesWithNumber() {
        expectStateClose();
        expectDeleteThenCreate("5541996047556", "{}");
        server.expect(requestTo("http://evolution.test/instance/connect/sabrina-decker?number=5541996047556"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("apikey", "test-key"))
                .andRespond(
                        withSuccess(
                                "{\"pairingCode\":\"WZYEH1YY\",\"code\":\"2@qr-payload\",\"count\":1}",
                                MediaType.APPLICATION_JSON));

        EvolutionWhatsAppClient.QrSnapshot qr = client.fetchPairingCode("41996047556");
        assertThat(qr.pairingCode()).isEqualTo("WZYEH1YY");
        server.verify();
    }

    @Test
    void fetchPairingCodeUsesCodeFromCreateBody() {
        expectStateClose();
        expectDeleteThenCreate(
                "5511987654321",
                "{\"qrcode\":{\"pairingCode\":\"CREATE01\"},\"instance\":{\"instanceName\":\"sabrina-decker\"}}");

        EvolutionWhatsAppClient.QrSnapshot qr = client.fetchPairingCode("11987654321");
        assertThat(qr.pairingCode()).isEqualTo("CREATE01");
        server.verify();
    }

    @Test
    void fetchPairingCodeRetriesOnceThenSucceeds() {
        expectStateClose();
        expectDeleteThenCreate("5511987654321", "{}");
        server.expect(requestTo("http://evolution.test/instance/connect/sabrina-decker?number=5511987654321"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"pairingCode\":null,\"code\":\"2@only-qr\",\"count\":1}",
                                MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://evolution.test/instance/connect/sabrina-decker?number=5511987654321"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"pairingCode\":\"RETRYOK1\",\"count\":2}",
                                MediaType.APPLICATION_JSON));

        EvolutionWhatsAppClient.QrSnapshot qr = client.fetchPairingCode("11987654321");
        assertThat(qr.pairingCode()).isEqualTo("RETRYOK1");
        server.verify();
    }

    @Test
    void fetchPairingCodeThrowsFastWhenStillEmpty() {
        expectStateClose();
        expectDeleteThenCreate("5511987654321", "{}");
        for (int i = 0; i < 2; i++) {
            server.expect(requestTo("http://evolution.test/instance/connect/sabrina-decker?number=5511987654321"))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(
                            withSuccess(
                                    "{\"pairingCode\":null,\"code\":\"2@still-qr\",\"count\":1}",
                                    MediaType.APPLICATION_JSON));
        }

        assertThatThrownBy(() -> client.fetchPairingCode("11987654321"))
                .isInstanceOf(EvolutionWhatsAppClient.EvolutionClientException.class)
                .hasMessageContaining("CONFIG_SESSION_PHONE_VERSION");
        server.verify();
    }

    @Test
    void restartUsesPostNotPut() {
        expectStateClose();
        // reconnect path when not open/missing → tryRestart POST
        server.expect(requestTo("http://evolution.test/instance/restart/sabrina-decker"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        expectStateClose(); // fetchQr
        expectStateClose(); // connect
        server.expect(requestTo("http://evolution.test/instance/connect/sabrina-decker"))
                .andRespond(
                        withSuccess(
                                "{\"base64\":\"data:image/png;base64,qq\",\"count\":1}",
                                MediaType.APPLICATION_JSON));

        client.reconnect();
        server.verify();
    }

    @Test
    void extractPairingCodeIgnoresQrCodeField() {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode body = mapper.createObjectNode();
        body.putNull("pairingCode");
        body.put("code", "2@y8eK+bjtEjUWy9/FOM");
        body.put("count", 1);
        assertThat(EvolutionWhatsAppClient.extractPairingCode(body)).isNull();

        body.put("pairingCode", "AbCd1234");
        assertThat(EvolutionWhatsAppClient.extractPairingCode(body)).isEqualTo("ABCD1234");
    }

    @Test
    void requireBrazilWhatsAppNumberNormalizesDddIncludingParana() {
        assertThat(EvolutionWhatsAppClient.requireBrazilWhatsAppNumber("41996047556"))
                .isEqualTo("5541996047556");
    }

    @Test
    void findContactsReturnsIndividualsAndSkipsGroups() {
        expectStateOpen();
        server.expect(requestTo("http://evolution.test/chat/findContacts/sabrina-decker"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("apikey", "test-key"))
                .andRespond(
                        withSuccess(
                                """
                                [
                                  {"remoteJid":"5511987654321@s.whatsapp.net","pushName":"Maria"},
                                  {"id":"120363@g.us","pushName":"Grupo"},
                                  {"remoteJid":"551199998888@s.whatsapp.net","pushName":"João"}
                                ]
                                """,
                                MediaType.APPLICATION_JSON));

        List<EvolutionWhatsAppClient.ContactSnapshot> contacts = client.findContacts();
        assertThat(contacts).hasSize(2);
        assertThat(contacts.get(0).name()).isEqualTo("João");
        assertThat(contacts.get(0).phone()).isEqualTo("1199998888");
        assertThat(contacts.get(1).name()).isEqualTo("Maria");
        assertThat(contacts.get(1).phone()).isEqualTo("11987654321");
        server.verify();
    }

    @Test
    void findContactsRequiresOpenSession() {
        expectStateClose();
        assertThatThrownBy(() -> client.findContacts())
                .isInstanceOf(EvolutionWhatsAppClient.EvolutionClientException.class)
                .hasMessageContaining("desconectado");
        server.verify();
    }

    @Test
    void parseContactsDedupesByCanonicalPhone() {
        ObjectMapper mapper = new ObjectMapper();
        ArrayNode rows = mapper.createArrayNode();
        ObjectNode a = rows.addObject();
        a.put("remoteJid", "5511987654321@s.whatsapp.net");
        a.put("pushName", "Maria");
        ObjectNode b = rows.addObject();
        b.put("id", "11987654321");
        b.put("pushName", "Maria 2");
        assertThat(EvolutionWhatsAppClient.parseContacts(rows)).hasSize(1);
    }

    private void expectStateClose() {
        server.expect(requestTo("http://evolution.test/instance/connectionState/sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"instance\":{\"instanceName\":\"sabrina-decker\",\"state\":\"close\"}}",
                                MediaType.APPLICATION_JSON));
    }

    private void expectStateOpen() {
        server.expect(requestTo("http://evolution.test/instance/connectionState/sabrina-decker"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(
                        withSuccess(
                                "{\"instance\":{\"instanceName\":\"sabrina-decker\",\"state\":\"open\"}}",
                                MediaType.APPLICATION_JSON));
    }

    private void expectDeleteThenCreate(String number, String createBody) {
        server.expect(requestTo("http://evolution.test/instance/delete/sabrina-decker"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withSuccess("{\"status\":\"SUCCESS\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://evolution.test/instance/create"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(createBody, MediaType.APPLICATION_JSON));
    }
}

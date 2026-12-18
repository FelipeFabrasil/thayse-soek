package com.sabrinadecker.scheduling.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Thin Evolution API client. Always scopes calls to {@link EvolutionProperties#getInstance()} so
 * sibling instances on a shared Evolution host (e.g. Carol) are never touched.
 */
@Component
public class EvolutionWhatsAppClient {

    private static final Logger log = LoggerFactory.getLogger(EvolutionWhatsAppClient.class);

    public static final String DISCONNECTED_DETAIL =
            "WhatsApp desconectado. Abra Conta → Conectar WhatsApp e escaneie o QR no celular.";

    /**
     * Keep pairing under the nginx/Caddy proxy budget. Prefer delete+recreate with {@code number}
     * over long connect polling (v2.2.x often never fills {@code pairingCode} on a stale instance).
     */
    static final int DEFAULT_PAIRING_ATTEMPTS = 2;

    static final long DEFAULT_PAIRING_RETRY_MS = 250L;

    /**
     * Evolution {@code /instance/connect} can block when the session is already open or stale.
     * Stay well under the web nginx {@code proxy_read_timeout} (60s) so the API returns JSON
     * instead of a blank nginx 502.
     */
    static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(5);

    static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(15);

    private static final Pattern EIGHT_CHAR_CODE = Pattern.compile("^[A-Za-z0-9]{8}$");

    private final EvolutionProperties properties;
    private final RestClient.Builder restClientBuilder;

    /** Package-visible so unit tests can skip sleeps. */
    int pairingAttempts = DEFAULT_PAIRING_ATTEMPTS;

    long pairingRetryMs = DEFAULT_PAIRING_RETRY_MS;

    /**
     * When {@code true}, each RestClient call uses connect/read timeouts. Unit tests that bind
     * {@link org.springframework.test.web.client.MockRestServiceServer} set this to {@code false}
     * so the mock request factory is not overwritten.
     */
    boolean applyHttpTimeouts = true;

    Duration connectTimeout = DEFAULT_CONNECT_TIMEOUT;

    Duration readTimeout = DEFAULT_READ_TIMEOUT;

    public EvolutionWhatsAppClient(
            EvolutionProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClientBuilder = restClientBuilder;
    }

    public SendResult sendText(String phone, String text) {
        if (!properties.isConfigured()) {
            String stubMessage =
                    "[STUB] WhatsApp não enviado — Evolution API desabilitada ou sem config. "
                            + "Destino="
                            + phone
                            + " Texto="
                            + text;
            log.info(stubMessage);
            return new SendResult(false, "stub", stubMessage);
        }

        ConnectionSnapshot connection = connectionState();
        if (!connection.connected()) {
            log.warn(
                    "WhatsApp send blocked — instance {} state={}",
                    properties.getInstance(),
                    connection.state());
            return new SendResult(false, "disconnected", DISCONNECTED_DETAIL);
        }

        String base = baseUrl();
        String url = base + "/message/sendText/" + properties.getInstance();
        String number = normalizePhone(phone);

        try {
            client()
                    .post()
                    .uri("/message/sendText/" + properties.getInstance())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("number", number, "text", text))
                    .retrieve()
                    .toBodilessEntity();

            log.info("WhatsApp reminder sent via Evolution to {} ({})", number, url);
            return new SendResult(true, "evolution", "Mensagem enviada via Evolution API");
        } catch (RestClientException ex) {
            log.error("Failed to send WhatsApp via Evolution: {}", ex.getMessage());
            if (looksDisconnected(ex)) {
                return new SendResult(false, "disconnected", DISCONNECTED_DETAIL);
            }
            return new SendResult(false, "evolution-error", ex.getMessage());
        }
    }

    public ConnectionSnapshot connectionState() {
        return connectionState(true);
    }

    /**
     * @param includePhone when {@code true} and state is open, also resolves owner digits via
     *     {@code fetchInstances}. QR / connect gates pass {@code false} so an already-open session
     *     returns in one cheap {@code connectionState} round-trip (avoids hanging on phone lookup
     *     then nginx 502).
     */
    public ConnectionSnapshot connectionState(boolean includePhone) {
        if (!properties.isConfigured()) {
            return ConnectionSnapshot.unconfigured();
        }
        try {
            JsonNode body =
                    client()
                            .get()
                            .uri("/instance/connectionState/" + properties.getInstance())
                            .retrieve()
                            .body(JsonNode.class);
            String state = readState(body);
            String phone =
                    includePhone && isOpenState(state) ? resolveOwnerPhone() : null;
            return new ConnectionSnapshot(true, true, state, properties.getInstance(), null, phone);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                return new ConnectionSnapshot(
                        true,
                        true,
                        "missing",
                        properties.getInstance(),
                        "Instância ainda não criada",
                        null);
            }
            log.warn("connectionState failed: {}", ex.getMessage());
            return new ConnectionSnapshot(
                    true, true, "error", properties.getInstance(), shortMessage(ex), null);
        } catch (RestClientException ex) {
            log.warn("connectionState unreachable: {}", ex.getMessage());
            return new ConnectionSnapshot(
                    true, false, "unreachable", properties.getInstance(), shortMessage(ex), null);
        }
    }

    /**
     * Ensures the configured instance exists, then returns QR payload when not yet connected.
     * Never creates or mutates any other instance name. Pass {@code force=true} only after the
     * owner confirms replacing an already-open session.
     */
    public QrSnapshot fetchQr() {
        return fetchQr(false);
    }

    public QrSnapshot fetchQr(boolean force) {
        if (!properties.isConfigured()) {
            return QrSnapshot.unconfigured();
        }
        // Fast path: one connectionState call, no fetchInstances — must stay under proxy budget.
        ConnectionSnapshot state = connectionState(false);
        if (state.connected()) {
            if (!force) {
                return new QrSnapshot(
                        true,
                        "open",
                        properties.getInstance(),
                        null,
                        null,
                        "WhatsApp já conectado");
            }
            logout();
        }
        return connect(null);
    }

    /**
     * Requests an 8-character phone pairing code from Evolution.
     *
     * <p>Evolution v2.3.x (same routes as 2.2): pairing is reliable when the number is set at
     * <strong>create</strong> time. We delete only {@link EvolutionProperties#getInstance()} and
     * recreate with {@code number}, {@code qrcode:false}, {@code WHATSAPP-BAILEYS}, then call {@code
     * connect?number=} at most twice (fast — avoids proxy timeouts). Never treats the QR {@code
     * code} (e.g. {@code 2@…}) as the pairing code. Never deletes an open session unless {@code
     * force=true}.
     */
    public QrSnapshot fetchPairingCode(String phone) {
        return fetchPairingCode(phone, false);
    }

    public QrSnapshot fetchPairingCode(String phone, boolean force) {
        String number = requireBrazilWhatsAppNumber(phone);
        if (!properties.isConfigured()) {
            return QrSnapshot.unconfigured();
        }

        ConnectionSnapshot state = connectionState(false);
        if (state.connected()) {
            if (!force) {
                return new QrSnapshot(
                        true,
                        "open",
                        properties.getInstance(),
                        null,
                        null,
                        "WhatsApp já conectado");
            }
            logout();
        }

        // Stale sessions return pairingCode:null forever — recreate this instance only.
        deleteInstanceQuietly();
        QrSnapshot fromCreate = createInstance(number, false);
        if (fromCreate != null && fromCreate.pairingCode() != null) {
            return fromCreate;
        }

        RestClientException lastError = null;
        int attempts = Math.max(1, pairingAttempts);
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                JsonNode body = requestConnect(number);
                logDebugConnectShape(body, true, attempt);
                String connectedState = readState(body);
                if (isOpenState(connectedState)) {
                    return new QrSnapshot(
                            true,
                            "open",
                            properties.getInstance(),
                            null,
                            null,
                            "WhatsApp já conectado");
                }
                String pairingCode = extractPairingCode(body);
                if (pairingCode != null) {
                    return new QrSnapshot(
                            true,
                            connectedState != null ? connectedState : "connecting",
                            properties.getInstance(),
                            null,
                            pairingCode,
                            null);
                }
                log.info(
                        "Evolution pairingCode still empty for {} (attempt {}/{})",
                        properties.getInstance(),
                        attempt,
                        attempts);
            } catch (RestClientException ex) {
                lastError = ex;
                log.warn(
                        "connect?number= failed attempt {}/{}: {}",
                        attempt,
                        attempts,
                        ex.getMessage());
            }
            if (attempt < attempts) {
                sleepQuietly(pairingRetryMs);
            }
        }

        throw new EvolutionClientException(
                "Código de pareamento não veio da Evolution. Confira CONFIG_SESSION_PHONE_VERSION"
                        + " no Evolution da Thayse, toque em Gerar código de novo, ou use QR no"
                        + " computador.",
                lastError);
    }

    private QrSnapshot connect(String numberOrNull) {
        if (!properties.isConfigured()) {
            return QrSnapshot.unconfigured();
        }

        ConnectionSnapshot state = connectionState(false);
        if (state.connected()) {
            return new QrSnapshot(
                    true,
                    "open",
                    properties.getInstance(),
                    null,
                    null,
                    "WhatsApp já conectado");
        }

        if ("missing".equals(state.state())) {
            createInstance(null, true);
        }

        try {
            JsonNode body = requestConnect(numberOrNull);
            logDebugConnectShape(body, numberOrNull != null && !numberOrNull.isBlank(), 1);

            String connectedState = readState(body);
            if (isOpenState(connectedState)) {
                return new QrSnapshot(
                        true,
                        "open",
                        properties.getInstance(),
                        null,
                        null,
                        "WhatsApp já conectado");
            }

            String base64 = extractQrBase64(body);
            String pairingCode = extractPairingCode(body);
            String nextState = connectedState != null ? connectedState : "connecting";

            if (base64 == null && pairingCode == null) {
                return new QrSnapshot(
                        true,
                        nextState,
                        properties.getInstance(),
                        null,
                        null,
                        "QR ainda não disponível — toque em Atualizar em instantes");
            }

            return new QrSnapshot(
                    true, nextState, properties.getInstance(), base64, pairingCode, null);
        } catch (RestClientException ex) {
            log.error("connect failed: {}", ex.getMessage());
            if (looksLikeTimeout(ex)) {
                // Re-check: Evolution often blocks on /connect when the session is already open.
                ConnectionSnapshot after = connectionState(false);
                if (after.connected()) {
                    return new QrSnapshot(
                            true,
                            "open",
                            properties.getInstance(),
                            null,
                            null,
                            "WhatsApp já conectado");
                }
                throw new EvolutionClientException(
                        "Evolution demorou demais no QR (timeout). Confira EVOLUTION_BASE_URL"
                                + " (=thayse-evolution-api) e toque em Atualizar QR.",
                        ex);
            }
            throw new EvolutionClientException("Não foi possível obter o QR do WhatsApp", ex);
        }
    }

    private JsonNode requestConnect(String numberOrNull) {
        boolean phonePairing = numberOrNull != null && !numberOrNull.isBlank();
        return client()
                .get()
                .uri(uriBuilder -> {
                    var builder =
                            uriBuilder.path("/instance/connect/" + properties.getInstance());
                    if (phonePairing) {
                        builder.queryParam("number", numberOrNull);
                    }
                    return builder.build();
                })
                .retrieve()
                .body(JsonNode.class);
    }

    /** Deletes only {@link EvolutionProperties#getInstance()} — never Carol / other names. */
    private void deleteInstanceQuietly() {
        String name = properties.getInstance();
        try {
            client()
                    .delete()
                    .uri("/instance/delete/" + name)
                    .retrieve()
                    .toBodilessEntity();
            log.info("Deleted Evolution instance {} before phone pairing recreate", name);
            sleepQuietly(Math.min(pairingRetryMs, 300L));
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() != 404) {
                log.info("delete {} before pairing: {}", name, ex.getMessage());
            }
        } catch (RestClientException ex) {
            log.info("delete {} before pairing skipped: {}", name, ex.getMessage());
        }
    }

    /** Normalizes DDD+number (or already-prefixed 55…) into digits for Evolution. */
    public static String requireBrazilWhatsAppNumber(String phone) {
        if (phone == null || phone.isBlank()) {
            throw new IllegalArgumentException("Informe o número do WhatsApp (DDD + número)");
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.startsWith("55") && digits.length() >= 12 && digits.length() <= 13) {
            return digits;
        }
        if (digits.length() == 10 || digits.length() == 11) {
            return "55" + digits;
        }
        throw new IllegalArgumentException(
                "Número inválido. Use DDD + número (ex.: 11987654321)");
    }

    /**
     * Lists individual WhatsApp contacts from Evolution {@code POST /chat/findContacts/{instance}}.
     * Requires an open session. Groups / broadcasts are skipped. Phones are returned in national
     * BR form when possible (DDD + number, without leading {@code 55}).
     */
    public List<ContactSnapshot> findContacts() {
        if (!properties.isConfigured()) {
            throw new EvolutionClientException(
                    "Evolution API não configurada neste ambiente", null);
        }
        ConnectionSnapshot connection = connectionState(false);
        if (!connection.connected()) {
            throw new EvolutionClientException(DISCONNECTED_DETAIL, null);
        }
        try {
            JsonNode body =
                    client()
                            .post()
                            .uri("/chat/findContacts/" + properties.getInstance())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(Map.of("where", Map.of()))
                            .retrieve()
                            .body(JsonNode.class);
            return parseContacts(body);
        } catch (EvolutionClientException ex) {
            throw ex;
        } catch (RestClientResponseException ex) {
            if (looksDisconnected(ex)) {
                throw new EvolutionClientException(DISCONNECTED_DETAIL, ex);
            }
            log.error("findContacts failed: {}", ex.getMessage());
            throw new EvolutionClientException(
                    "Não foi possível listar os contatos do WhatsApp", ex);
        } catch (RestClientException ex) {
            if (looksDisconnected(ex)) {
                throw new EvolutionClientException(DISCONNECTED_DETAIL, ex);
            }
            log.error("findContacts unreachable: {}", ex.getMessage());
            throw new EvolutionClientException(
                    "Não foi possível listar os contatos do WhatsApp", ex);
        }
    }

    /** Package-visible for unit tests. */
    static List<ContactSnapshot> parseContacts(JsonNode body) {
        List<ContactSnapshot> contacts = new ArrayList<>();
        if (body == null || body.isNull() || body.isMissingNode()) {
            return contacts;
        }
        JsonNode rows = body;
        if (body.isObject()) {
            for (String key : new String[] {"contacts", "data", "response", "records"}) {
                if (body.has(key) && body.get(key).isArray()) {
                    rows = body.get(key);
                    break;
                }
            }
        }
        if (!rows.isArray()) {
            return contacts;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode row : rows) {
            ContactSnapshot contact = contactFromNode(row);
            if (contact == null) {
                continue;
            }
            String key = canonicalPhoneDigits(contact.phone());
            if (key == null || !seen.add(key)) {
                continue;
            }
            contacts.add(contact);
        }
        contacts.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return contacts;
    }

    private static ContactSnapshot contactFromNode(JsonNode row) {
        if (row == null || !row.isObject()) {
            return null;
        }
        String jid = firstText(row, "remoteJid", "id", "jid", "number");
        if (jid == null || !isIndividualWhatsAppJid(jid)) {
            return null;
        }
        String digits = digitsFromJid(jid);
        if (digits == null) {
            return null;
        }
        String phone = toStoredPhone(digits);
        String name = firstText(row, "pushName", "notify", "notifyName", "name", "verifiedName");
        if (name == null || name.isBlank()) {
            name = phone;
        }
        return new ContactSnapshot(name.trim(), phone);
    }

    static boolean isIndividualWhatsAppJid(String raw) {
        String value = raw.trim().toLowerCase();
        if (value.contains("@g.us")
                || value.contains("@broadcast")
                || value.contains("@newsletter")
                || value.contains("status@")) {
            return false;
        }
        // Plain digits (Evolution "number" field) or classic @s.whatsapp.net JIDs.
        if (!value.contains("@")) {
            String digits = value.replaceAll("\\D", "");
            return digits.length() >= 10;
        }
        return value.contains("@s.whatsapp.net") || value.endsWith("@c.us");
    }

    /**
     * Canonical digits for duplicate checks: always with country code when BR (55 + 10/11).
     */
    public static String canonicalPhoneDigits(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.isEmpty()) {
            return null;
        }
        if (digits.startsWith("55") && digits.length() >= 12 && digits.length() <= 13) {
            return digits;
        }
        if (digits.length() == 10 || digits.length() == 11) {
            return "55" + digits;
        }
        return digits;
    }

    /** Prefer national BR storage (DDD+número) to match the clients form. */
    public static String toStoredPhone(String digitsOrPhone) {
        String digits = digitsOrPhone == null ? "" : digitsOrPhone.replaceAll("\\D", "");
        if (digits.startsWith("55") && (digits.length() == 12 || digits.length() == 13)) {
            return digits.substring(2);
        }
        return digits;
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = textOrNull(node, field);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    public ConnectionSnapshot logout() {
        if (!properties.isConfigured()) {
            return ConnectionSnapshot.unconfigured();
        }
        try {
            client()
                    .delete()
                    .uri("/instance/logout/" + properties.getInstance())
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() != 404) {
                throw new EvolutionClientException("Falha ao desconectar o WhatsApp", ex);
            }
        } catch (RestClientException ex) {
            throw new EvolutionClientException("Falha ao desconectar o WhatsApp", ex);
        }
        // Wipe instance so findContacts cannot return a previous phone's synced agenda.
        deleteInstanceQuietly();
        return connectionState();
    }

    public QrSnapshot reconnect() {
        if (!properties.isConfigured()) {
            return QrSnapshot.unconfigured();
        }
        ConnectionSnapshot before = connectionState();
        if (before.connected()) {
            logout();
        } else if ("missing".equals(before.state())) {
            createInstance(null, true);
        } else {
            tryRestart();
        }
        return fetchQr();
    }

    /**
     * @param number optional WhatsApp number (with country code) for phone pairing at create time
     * @param wantQr whether Evolution should prefer QR payload on create
     * @return snapshot when create body already includes a pairing code; otherwise {@code null}
     */
    private QrSnapshot createInstance(String number, boolean wantQr) {
        String name = properties.getInstance();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("instanceName", name);
        payload.put("qrcode", wantQr);
        payload.put("integration", "WHATSAPP-BAILEYS");
        if (number != null && !number.isBlank()) {
            payload.put("number", number);
        }
        try {
            JsonNode body =
                    client()
                            .post()
                            .uri("/instance/create")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(payload)
                            .retrieve()
                            .body(JsonNode.class);
            log.info("Created Evolution instance {} (qrcode={}, hasNumber={})", name, wantQr, number != null);
            logDebugConnectShape(body, number != null, 0);
            String pairingCode = extractPairingCode(body);
            if (pairingCode != null) {
                return new QrSnapshot(
                        true, "connecting", name, null, pairingCode, null);
            }
            // Create responses sometimes nest under qrcode.
            if (body != null && body.has("qrcode")) {
                pairingCode = extractPairingCode(body.get("qrcode"));
                if (pairingCode != null) {
                    return new QrSnapshot(
                            true, "connecting", name, null, pairingCode, null);
                }
            }
            return null;
        } catch (RestClientResponseException ex) {
            String responseBody = ex.getResponseBodyAsString();
            if (ex.getStatusCode().value() == 403
                    || (responseBody != null && responseBody.toLowerCase().contains("already"))) {
                log.info("Evolution instance {} already present", name);
                return null;
            }
            throw new EvolutionClientException("Não foi possível criar a instância WhatsApp", ex);
        } catch (RestClientException ex) {
            throw new EvolutionClientException("Não foi possível criar a instância WhatsApp", ex);
        }
    }

    /**
     * Evolution v2 connect body uses {@code pairingCode} for the 8-char phone code. The sibling
     * {@code code} field is the QR string (often {@code 2@…}) and must not be shown as the code.
     */
    static String extractPairingCode(JsonNode body) {
        if (body == null || body.isNull() || body.isMissingNode()) {
            return null;
        }
        String direct = normalizePairingCode(textOrNull(body, "pairingCode"));
        if (direct != null) {
            return direct;
        }
        for (String nest : new String[] {"qrcode", "qr", "qrCode", "instance"}) {
            if (body.has(nest) && body.get(nest).isObject()) {
                String nested = normalizePairingCode(textOrNull(body.get(nest), "pairingCode"));
                if (nested != null) {
                    return nested;
                }
            }
        }
        // Rare builds put the 8-char value in "code" — only accept if it looks like a pairing code.
        String maybeCode = normalizePairingCode(textOrNull(body, "code"));
        if (maybeCode != null) {
            return maybeCode;
        }
        return null;
    }

    static String normalizePairingCode(String raw) {
        if (raw == null || raw.isBlank() || "null".equalsIgnoreCase(raw.trim())) {
            return null;
        }
        String compact = raw.replace("-", "").replace(" ", "").trim();
        if (EIGHT_CHAR_CODE.matcher(compact).matches()) {
            return compact.toUpperCase();
        }
        return null;
    }

    private void logDebugConnectShape(JsonNode body, boolean phonePairing, int attempt) {
        if (!log.isDebugEnabled()) {
            return;
        }
        if (body == null) {
            log.debug(
                    "Evolution connect response null (phonePairing={}, attempt={}, instance={})",
                    phonePairing,
                    attempt,
                    properties.getInstance());
            return;
        }
        String keys = body.isObject() ? body.fieldNames().hasNext()
                ? String.join(",", iterableToList(body.fieldNames()))
                : "" : body.getNodeType().name();
        String pairing = textOrNull(body, "pairingCode");
        String code = textOrNull(body, "code");
        boolean hasBase64 = body.has("base64") && !body.get("base64").isNull();
        Integer count = body.has("count") && body.get("count").canConvertToInt()
                ? body.get("count").asInt()
                : null;
        log.debug(
                "Evolution connect shape instance={} phonePairing={} attempt={} keys=[{}]"
                        + " pairingCodePresent={} pairingCodeLen={} codeLooksLikeQr={} codeLen={}"
                        + " hasBase64={} count={}",
                properties.getInstance(),
                phonePairing,
                attempt,
                keys,
                pairing != null && !pairing.isBlank() && !"null".equalsIgnoreCase(pairing),
                pairing == null ? 0 : pairing.length(),
                code != null && code.contains("@"),
                code == null ? 0 : Math.min(code.length(), 64),
                hasBase64,
                count);
    }

    private static java.util.List<String> iterableToList(Iterator<String> it) {
        java.util.ArrayList<String> list = new java.util.ArrayList<>();
        while (it.hasNext()) {
            list.add(it.next());
        }
        return list;
    }

    private static void sleepQuietly(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    /** Evolution v2.2+/v2.3.x: restart is POST {@code /instance/restart/{instance}} (not PUT). */
    private void tryRestart() {
        try {
            client()
                    .post()
                    .uri("/instance/restart/" + properties.getInstance())
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.info("restart skipped for {}: {}", properties.getInstance(), ex.getMessage());
        }
    }

    private RestClient client() {
        RestClient.Builder builder =
                restClientBuilder
                        .baseUrl(baseUrl())
                        .defaultHeader("apikey", properties.getApiKey());
        if (applyHttpTimeouts) {
            HttpClient httpClient =
                    HttpClient.newBuilder().connectTimeout(connectTimeout).build();
            JdkClientHttpRequestFactory requestFactory =
                    new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(readTimeout);
            builder = builder.requestFactory(requestFactory);
        }
        return builder.build();
    }

    private String baseUrl() {
        return properties.getBaseUrl().replaceAll("/$", "");
    }

    private static String normalizePhone(String phone) {
        String digits = phone.replaceAll("\\D", "");
        if (digits.startsWith("55")) {
            return digits;
        }
        if (digits.length() <= 11) {
            return "55" + digits;
        }
        return digits;
    }

    private static boolean looksDisconnected(RestClientException ex) {
        String msg = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase();
        return msg.contains("not connected")
                || msg.contains("connection closed")
                || msg.contains("\"close\"")
                || msg.contains("disconnect");
    }

    private static String readState(JsonNode body) {
        if (body == null) {
            return null;
        }
        if (body.has("instance") && body.get("instance").has("state")) {
            return body.get("instance").get("state").asText(null);
        }
        if (body.has("state")) {
            return body.get("state").asText(null);
        }
        return null;
    }

    /** Baileys / Evolution v2 use {@code open}; some UIs label that as CONNECTED. */
    public static boolean isOpenState(String state) {
        if (state == null || state.isBlank()) {
            return false;
        }
        return "open".equalsIgnoreCase(state) || "connected".equalsIgnoreCase(state);
    }

    private static boolean looksLikeTimeout(Throwable ex) {
        for (Throwable cur = ex; cur != null; cur = cur.getCause()) {
            String name = cur.getClass().getName().toLowerCase();
            String msg = cur.getMessage() == null ? "" : cur.getMessage().toLowerCase();
            if (name.contains("timeout")
                    || msg.contains("timed out")
                    || msg.contains("timeout")
                    || msg.contains("httpclient.readtimeout")
                    || msg.contains("read timed out")) {
                return true;
            }
        }
        return false;
    }

    /** Best-effort owner number for the open session (never throws). */
    private String resolveOwnerPhone() {
        try {
            JsonNode body =
                    client()
                            .get()
                            .uri(uriBuilder ->
                                    uriBuilder
                                            .path("/instance/fetchInstances")
                                            .queryParam("instanceName", properties.getInstance())
                                            .build())
                            .retrieve()
                            .body(JsonNode.class);
            String owner = extractOwnerPhone(body);
            String createNumber = extractCreateNumber(body);
            if (owner != null
                    && createNumber != null
                    && !canonicalPhoneDigits(owner).equals(canonicalPhoneDigits(createNumber))) {
                // Evolution keeps create-time "number" (pairing input) separate from live ownerJid.
                log.warn(
                        "Evolution instance {} ownerJid={} differs from create number={} — UI uses"
                                + " ownerJid; stale contacts may remain until the instance is deleted",
                        properties.getInstance(),
                        owner,
                        createNumber);
            }
            return owner;
        } catch (RestClientException ex) {
            log.debug("owner phone lookup skipped: {}", ex.getMessage());
            return null;
        }
    }

    /**
     * Live WhatsApp account for an open Baileys session. Prefer {@code ownerJid} / {@code wuid}
     * over Evolution's create-time {@code number} (the pairing input, which can be a different
     * phone and must not be shown as "connected").
     */
    static String extractOwnerPhone(JsonNode body) {
        String fromOwner = findPhoneField(body, "ownerJid", "owner", "wuid");
        if (fromOwner != null) {
            return fromOwner;
        }
        // Only when Evolution has not yet populated ownerJid (connecting / legacy payloads).
        return findPhoneField(body, "number", "phone");
    }

    /** Create-time pairing number only — never use for "who is connected" when ownerJid exists. */
    static String extractCreateNumber(JsonNode body) {
        return findPhoneField(body, "number", "phone");
    }

    private static String findPhoneField(JsonNode body, String... keys) {
        if (body == null || body.isNull() || body.isMissingNode()) {
            return null;
        }
        if (body.isArray()) {
            if (body.isEmpty()) {
                return null;
            }
            return findPhoneField(body.get(0), keys);
        }
        for (String key : keys) {
            String digits = digitsFromJid(textOrNull(body, key));
            if (digits != null) {
                return digits;
            }
        }
        if (body.has("instance")) {
            return findPhoneField(body.get("instance"), keys);
        }
        return null;
    }

    static String digitsFromJid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String local = raw.split("@", 2)[0];
        String beforeDevice = local.split(":", 2)[0];
        String digits = beforeDevice.replaceAll("\\D", "");
        return digits.length() >= 10 ? digits : null;
    }

    private static String extractQrBase64(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String direct = textOrNull(node, "base64");
        if (direct != null && !direct.isBlank()) {
            return normalizeDataUrl(direct);
        }
        // Some Evolution builds nest base64 under qrcode / qr.
        for (String key : new String[] {"qrcode", "qr", "qrCode"}) {
            if (node.has(key)) {
                String nested = extractQrBase64(node.get(key));
                if (nested != null) {
                    return nested;
                }
            }
        }
        // Last resort: scan one level for a data:image / long base64 field.
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            if (entry.getValue() != null && entry.getValue().isTextual()) {
                String value = entry.getValue().asText();
                if (value.startsWith("data:image") || (value.length() > 200 && looksBase64(value))) {
                    return normalizeDataUrl(value);
                }
            }
        }
        return null;
    }

    private static String normalizeDataUrl(String value) {
        if (value.startsWith("data:")) {
            return value;
        }
        return "data:image/png;base64," + value;
    }

    private static boolean looksBase64(String value) {
        return value.matches("^[A-Za-z0-9+/=\\r\\n]+$");
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String value = node.get(field).asText(null);
        return value == null || value.isBlank() ? null : value;
    }

    private static String shortMessage(Exception ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return msg.length() > 180 ? msg.substring(0, 180) + "…" : msg;
    }

    public record SendResult(boolean sent, String mode, String detail) {}

    public record ContactSnapshot(String name, String phone) {}

    public record ConnectionSnapshot(
            boolean configured,
            boolean reachable,
            String state,
            String instance,
            String detail,
            String phone) {

        public static ConnectionSnapshot unconfigured() {
            return new ConnectionSnapshot(
                    false,
                    false,
                    "disabled",
                    null,
                    "Evolution API não configurada neste ambiente",
                    null);
        }

        public boolean connected() {
            return configured && reachable && isOpenState(state);
        }

        public String statusLabel() {
            if (!configured) {
                return "desconectado";
            }
            if (connected()) {
                return "conectado";
            }
            return "desconectado";
        }
    }

    public record QrSnapshot(
            boolean configured,
            String state,
            String instance,
            String qrBase64,
            String pairingCode,
            String detail) {

        public static QrSnapshot unconfigured() {
            return new QrSnapshot(
                    false,
                    "disabled",
                    null,
                    null,
                    null,
                    "Evolution API não configurada neste ambiente");
        }
    }

    public static class EvolutionClientException extends RuntimeException {
        public EvolutionClientException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}

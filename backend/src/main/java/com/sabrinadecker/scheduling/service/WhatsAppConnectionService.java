package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.Client;
import com.sabrinadecker.scheduling.repository.ClientRepository;
import com.sabrinadecker.scheduling.web.dto.WhatsAppContactResponse;
import com.sabrinadecker.scheduling.web.dto.WhatsAppQrResponse;
import com.sabrinadecker.scheduling.web.dto.WhatsAppStatusResponse;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.ConnectionSnapshot;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.ContactSnapshot;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.EvolutionClientException;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.QrSnapshot;
import static com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.canonicalPhoneDigits;
import static com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient.isOpenState;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WhatsAppConnectionService {

    /** Reuse the same pairing code inside this window — avoid delete+recreate storms. */
    static final long PAIRING_CACHE_TTL_MS = 50_000L;

    private final EvolutionWhatsAppClient whatsAppClient;
    private final ClientRepository clientRepository;
    private final Object pairingLock = new Object();
    private CachedPairing cachedPairing;

    public WhatsAppConnectionService(
            EvolutionWhatsAppClient whatsAppClient, ClientRepository clientRepository) {
        this.whatsAppClient = whatsAppClient;
        this.clientRepository = clientRepository;
    }

    public WhatsAppStatusResponse status() {
        WhatsAppStatusResponse response = toStatus(whatsAppClient.connectionState());
        if (response.connected()) {
            clearPairingCache();
        }
        return response;
    }

    /**
     * Contacts from the connected Evolution instance, marked when the phone already exists as a
     * client. HTTP 503 when WhatsApp is offline so the UI can show a clear connect message.
     */
    @Transactional(readOnly = true)
    public List<WhatsAppContactResponse> contacts() {
        try {
            List<ContactSnapshot> contacts = whatsAppClient.findContacts();
            Set<String> existing = existingClientPhones();
            return contacts.stream()
                    .map(
                            c ->
                                    new WhatsAppContactResponse(
                                            c.name(),
                                            c.phone(),
                                            existing.contains(canonicalPhoneDigits(c.phone()))))
                    .toList();
        } catch (EvolutionClientException ex) {
            String message =
                    ex.getMessage() == null || ex.getMessage().isBlank()
                            ? EvolutionWhatsAppClient.DISCONNECTED_DETAIL
                            : ex.getMessage();
            HttpStatus status =
                    message.toLowerCase().contains("desconectado")
                                    || message.toLowerCase().contains("não configurada")
                            ? HttpStatus.SERVICE_UNAVAILABLE
                            : HttpStatus.BAD_GATEWAY;
            throw new ResponseStatusException(status, message, ex);
        }
    }

    private Set<String> existingClientPhones() {
        Set<String> phones = new HashSet<>();
        for (Client client : clientRepository.findAll()) {
            String canonical = canonicalPhoneDigits(client.getPhone());
            if (canonical != null) {
                phones.add(canonical);
            }
        }
        return phones;
    }

    public WhatsAppQrResponse qr() {
        return qr(false);
    }

    /**
     * @param force when {@code true}, replaces an open session (logout then new QR). Without force,
     *     an already-connected instance is left untouched.
     */
    public WhatsAppQrResponse qr(boolean force) {
        try {
            return toQr(whatsAppClient.fetchQr(force));
        } catch (EvolutionClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, ex.getMessage(), ex);
        }
    }

    public WhatsAppQrResponse pairingCode(String phone) {
        return pairingCode(phone, false);
    }

    public WhatsAppQrResponse pairingCode(String phone, boolean force) {
        try {
            String number = EvolutionWhatsAppClient.requireBrazilWhatsAppNumber(phone);
            synchronized (pairingLock) {
                long now = System.currentTimeMillis();
                if (!force && cachedPairing != null && cachedPairing.validFor(number, now)) {
                    return cachedPairing.response();
                }

                WhatsAppQrResponse response = toQr(whatsAppClient.fetchPairingCode(number, force));
                if (response.connected()) {
                    clearPairingCacheUnlocked();
                    return response;
                }
                if (response.pairingCode() == null || response.pairingCode().isBlank()) {
                    // 422 — clear JSON for the UI; never 502 (that looks like a proxy failure).
                    throw new ResponseStatusException(
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            response.detail() != null
                                    ? response.detail()
                                    : "Código de pareamento não disponível. Tente Gerar código de novo.");
                }
                cachedPairing = new CachedPairing(number, response, now);
                return response;
            }
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        } catch (EvolutionClientException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage(), ex);
        }
    }

    public WhatsAppStatusResponse disconnect() {
        clearPairingCache();
        try {
            return toStatus(whatsAppClient.logout());
        } catch (EvolutionClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, ex.getMessage(), ex);
        }
    }

    public WhatsAppQrResponse reconnect() {
        clearPairingCache();
        try {
            // Explicit reconnect endpoint — intentional session replace after UI confirmation.
            return toQr(whatsAppClient.reconnect());
        } catch (EvolutionClientException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, ex.getMessage(), ex);
        }
    }

    void clearPairingCache() {
        synchronized (pairingLock) {
            clearPairingCacheUnlocked();
        }
    }

    private void clearPairingCacheUnlocked() {
        cachedPairing = null;
    }

    /** Package-visible for tests. */
    CachedPairing cachedPairing() {
        synchronized (pairingLock) {
            return cachedPairing;
        }
    }

    private static WhatsAppStatusResponse toStatus(ConnectionSnapshot snapshot) {
        return new WhatsAppStatusResponse(
                snapshot.configured(),
                snapshot.connected(),
                snapshot.statusLabel(),
                snapshot.state(),
                snapshot.instance(),
                snapshot.detail(),
                snapshot.phone());
    }

    private static WhatsAppQrResponse toQr(QrSnapshot snapshot) {
        boolean connected = snapshot.configured() && isOpenState(snapshot.state());
        String status = !snapshot.configured() ? "desconectado" : connected ? "conectado" : "desconectado";
        return new WhatsAppQrResponse(
                snapshot.configured(),
                connected,
                status,
                snapshot.state(),
                snapshot.instance(),
                snapshot.qrBase64(),
                snapshot.pairingCode(),
                snapshot.detail());
    }

    record CachedPairing(String phone, WhatsAppQrResponse response, long issuedAtMs) {
        boolean validFor(String phoneDigits, long nowMs) {
            return phone.equals(phoneDigits)
                    && response != null
                    && response.pairingCode() != null
                    && !response.pairingCode().isBlank()
                    && nowMs - issuedAtMs < PAIRING_CACHE_TTL_MS;
        }
    }
}

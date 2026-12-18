package com.sabrinadecker.scheduling.web;

import com.sabrinadecker.scheduling.service.WhatsAppConnectionService;
import com.sabrinadecker.scheduling.web.dto.WhatsAppContactResponse;
import com.sabrinadecker.scheduling.web.dto.WhatsAppPairingRequest;
import com.sabrinadecker.scheduling.web.dto.WhatsAppQrResponse;
import com.sabrinadecker.scheduling.web.dto.WhatsAppStatusResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/whatsapp")
public class WhatsAppController {

    private final WhatsAppConnectionService whatsAppConnectionService;

    public WhatsAppController(WhatsAppConnectionService whatsAppConnectionService) {
        this.whatsAppConnectionService = whatsAppConnectionService;
    }

    @GetMapping("/status")
    public WhatsAppStatusResponse status() {
        return whatsAppConnectionService.status();
    }

    /** Contacts from Evolution findContacts — requires WhatsApp connected (else HTTP 503). */
    @GetMapping("/contacts")
    public List<WhatsAppContactResponse> contacts() {
        return whatsAppConnectionService.contacts();
    }

    /**
     * QR connect. Without {@code force}, an already-open session is left alone. Pass {@code
     * force=true} only after the owner confirms replacing the current WhatsApp.
     */
    @GetMapping("/qr")
    public WhatsAppQrResponse qr(
            @RequestParam(name = "force", defaultValue = "false") boolean force) {
        return whatsAppConnectionService.qr(force);
    }

    /**
     * Same-phone pairing: Evolution connect with {@code number} → 8-char code. Pass {@code
     * force:true} to replace a cached code or an already-connected session (after UI confirm);
     * otherwise a recent code (~50s) is reused and open sessions are not deleted.
     */
    @PostMapping("/pairing-code")
    public WhatsAppQrResponse pairingCode(@Valid @RequestBody WhatsAppPairingRequest request) {
        return whatsAppConnectionService.pairingCode(request.phone(), request.forceRequested());
    }

    @PostMapping("/disconnect")
    public WhatsAppStatusResponse disconnect() {
        return whatsAppConnectionService.disconnect();
    }

    @PostMapping("/reconnect")
    public WhatsAppQrResponse reconnect() {
        return whatsAppConnectionService.reconnect();
    }
}

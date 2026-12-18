package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.Client;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.repository.ClientRepository;
import com.sabrinadecker.scheduling.web.dto.ClientImportRequest;
import com.sabrinadecker.scheduling.web.dto.ClientImportResponse;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ClientResponse;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ClientService {

    private final ClientRepository repository;
    private final AppointmentRepository appointmentRepository;

    public ClientService(ClientRepository repository, AppointmentRepository appointmentRepository) {
        this.repository = repository;
        this.appointmentRepository = appointmentRepository;
    }

    @Transactional(readOnly = true)
    public List<ClientResponse> list() {
        return repository.findAllByOrderByNameAsc().stream().map(ClientResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ClientResponse get(Long id) {
        return ClientResponse.from(findOrThrow(id));
    }

    @Transactional
    public ClientResponse create(ClientRequest request) {
        assertPhoneAvailable(request.phone(), null);
        Client client = new Client();
        apply(client, request);
        return ClientResponse.from(repository.save(client));
    }

    @Transactional
    public ClientResponse update(Long id, ClientRequest request) {
        Client client = findOrThrow(id);
        assertPhoneAvailable(request.phone(), id);
        apply(client, request);
        return ClientResponse.from(repository.save(client));
    }

    /**
     * Creates clients from WhatsApp contacts, skipping phones that already exist (with or without
     * country code 55).
     */
    @Transactional
    public ClientImportResponse importFromWhatsApp(ClientImportRequest request) {
        Set<String> existing = new HashSet<>();
        for (Client client : repository.findAll()) {
            String canonical = EvolutionWhatsAppClient.canonicalPhoneDigits(client.getPhone());
            if (canonical != null) {
                existing.add(canonical);
            }
        }

        List<ClientResponse> createdClients = new ArrayList<>();
        int skipped = 0;
        Set<String> seenInBatch = new HashSet<>();

        for (ClientImportRequest.Contact contact : request.contacts()) {
            String canonical = EvolutionWhatsAppClient.canonicalPhoneDigits(contact.phone());
            if (canonical == null) {
                skipped++;
                continue;
            }
            if (existing.contains(canonical) || !seenInBatch.add(canonical)) {
                skipped++;
                continue;
            }
            Client client = new Client();
            client.setName(contact.name().trim());
            client.setPhone(EvolutionWhatsAppClient.toStoredPhone(canonical));
            client.setEmail(null);
            client.setNotes(null);
            createdClients.add(ClientResponse.from(repository.save(client)));
            existing.add(canonical);
        }

        return new ClientImportResponse(createdClients.size(), skipped, createdClients);
    }

    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente não encontrado");
        }
        // Cascade: remove appointments first so FK client_id does not block the client row.
        appointmentRepository.deleteByClientId(id);
        repository.deleteById(id);
    }

    Client findEntity(Long id) {
        return findOrThrow(id);
    }

    private Client findOrThrow(Long id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente não encontrado"));
    }

    private void apply(Client client, ClientRequest request) {
        client.setName(request.name().trim());
        String canonical = EvolutionWhatsAppClient.canonicalPhoneDigits(request.phone());
        if (canonical == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe um WhatsApp válido");
        }
        client.setPhone(EvolutionWhatsAppClient.toStoredPhone(canonical));
        client.setEmail(blankToNull(request.email()));
        client.setNotes(blankToNull(request.notes()));
    }

    private void assertPhoneAvailable(String phone, Long excludeId) {
        String canonical = EvolutionWhatsAppClient.canonicalPhoneDigits(phone);
        if (canonical == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe um WhatsApp válido");
        }
        for (Client existing : repository.findAll()) {
            if (excludeId != null && excludeId.equals(existing.getId())) {
                continue;
            }
            if (canonical.equals(EvolutionWhatsAppClient.canonicalPhoneDigits(existing.getPhone()))) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Já existe cliente com este WhatsApp");
            }
        }
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}

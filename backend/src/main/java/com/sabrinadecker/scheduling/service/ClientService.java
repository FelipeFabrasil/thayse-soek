package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.Client;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.repository.ClientRepository;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ClientResponse;
import java.util.List;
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
        Client client = new Client();
        apply(client, request);
        return ClientResponse.from(repository.save(client));
    }

    @Transactional
    public ClientResponse update(Long id, ClientRequest request) {
        Client client = findOrThrow(id);
        apply(client, request);
        return ClientResponse.from(repository.save(client));
    }

    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente não encontrado");
        }
        if (appointmentRepository.existsByClientId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cliente possui agendamentos e não pode ser excluído");
        }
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
        client.setPhone(request.phone().trim());
        client.setEmail(blankToNull(request.email()));
        client.setNotes(blankToNull(request.notes()));
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}

package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.ServiceOffering;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.repository.ServiceOfferingRepository;
import com.sabrinadecker.scheduling.web.dto.ServiceRequest;
import com.sabrinadecker.scheduling.web.dto.ServiceResponse;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ServiceOfferingService {

    private final ServiceOfferingRepository repository;
    private final AppointmentRepository appointmentRepository;

    public ServiceOfferingService(
            ServiceOfferingRepository repository, AppointmentRepository appointmentRepository) {
        this.repository = repository;
        this.appointmentRepository = appointmentRepository;
    }

    @Transactional(readOnly = true)
    public List<ServiceResponse> list() {
        return repository.findAllByOrderByNameAsc().stream().map(ServiceResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ServiceResponse get(Long id) {
        return ServiceResponse.from(findOrThrow(id));
    }

    @Transactional
    public ServiceResponse create(ServiceRequest request) {
        assertUniqueName(request.name(), null);
        ServiceOffering service = new ServiceOffering();
        apply(service, request);
        return ServiceResponse.from(repository.save(service));
    }

    @Transactional
    public ServiceResponse update(Long id, ServiceRequest request) {
        ServiceOffering service = findOrThrow(id);
        assertUniqueName(request.name(), id);
        apply(service, request);
        return ServiceResponse.from(repository.save(service));
    }

    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado");
        }
        if (appointmentRepository.existsByServiceId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Serviço possui agendamentos e não pode ser excluído");
        }
        repository.deleteById(id);
    }

    private ServiceOffering findOrThrow(Long id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado"));
    }

    private void assertUniqueName(String name, Long excludeId) {
        String normalized = name == null ? "" : name.trim();
        repository
                .findByNameIgnoreCase(normalized)
                .ifPresent(
                        existing -> {
                            if (excludeId == null || !existing.getId().equals(excludeId)) {
                                throw new ResponseStatusException(
                                        HttpStatus.CONFLICT, "Já existe um serviço com este nome");
                            }
                        });
    }

    private void apply(ServiceOffering service, ServiceRequest request) {
        service.setName(request.name().trim());
        service.setDescription(request.description());
        Integer duration = request.durationMinutes();
        if (duration != null && (duration < 15 || duration > 720)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Duração sugerida deve estar entre 15 e 720 minutos");
        }
        service.setDurationMinutes(duration);
        service.setPrice(request.price());
        service.setActive(request.active() == null || request.active());
    }
}

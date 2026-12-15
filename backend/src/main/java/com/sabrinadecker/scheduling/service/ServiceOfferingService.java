package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.ServiceOffering;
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

    public ServiceOfferingService(ServiceOfferingRepository repository) {
        this.repository = repository;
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
        ServiceOffering service = new ServiceOffering();
        apply(service, request);
        return ServiceResponse.from(repository.save(service));
    }

    @Transactional
    public ServiceResponse update(Long id, ServiceRequest request) {
        ServiceOffering service = findOrThrow(id);
        apply(service, request);
        return ServiceResponse.from(repository.save(service));
    }

    @Transactional
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado");
        }
        repository.deleteById(id);
    }

    private ServiceOffering findOrThrow(Long id) {
        return repository
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado"));
    }

    private void apply(ServiceOffering service, ServiceRequest request) {
        service.setName(request.name().trim());
        service.setDescription(request.description());
        service.setDurationMinutes(request.durationMinutes());
        service.setPrice(request.price());
        service.setActive(request.active() == null || request.active());
    }
}

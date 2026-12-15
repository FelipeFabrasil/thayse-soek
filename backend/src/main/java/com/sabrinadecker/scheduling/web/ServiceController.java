package com.sabrinadecker.scheduling.web;

import com.sabrinadecker.scheduling.service.PriceCatalogPdfService;
import com.sabrinadecker.scheduling.service.ServiceOfferingService;
import com.sabrinadecker.scheduling.web.dto.ServiceRequest;
import com.sabrinadecker.scheduling.web.dto.ServiceResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/services")
public class ServiceController {

    private final ServiceOfferingService service;
    private final PriceCatalogPdfService priceCatalogPdfService;

    public ServiceController(
            ServiceOfferingService service, PriceCatalogPdfService priceCatalogPdfService) {
        this.service = service;
        this.priceCatalogPdfService = priceCatalogPdfService;
    }

    @GetMapping
    public List<ServiceResponse> list() {
        return service.list();
    }

    @GetMapping(value = "/price-catalog.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> downloadPriceCatalog() {
        byte[] pdf = priceCatalogPdfService.generate();
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"tabela-de-valores.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping("/{id:\\d+}")
    public ServiceResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ServiceResponse create(@Valid @RequestBody ServiceRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id:\\d+}")
    public ServiceResponse update(@PathVariable Long id, @Valid @RequestBody ServiceRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id:\\d+}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}

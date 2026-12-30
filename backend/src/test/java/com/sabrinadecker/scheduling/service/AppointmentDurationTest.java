package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sabrinadecker.scheduling.domain.Appointment;
import com.sabrinadecker.scheduling.domain.ServiceOffering;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.repository.ServiceOfferingRepository;
import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.AppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentSlotRequest;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckResponse;
import com.sabrinadecker.scheduling.web.dto.ServiceRequest;
import com.sabrinadecker.scheduling.web.dto.ServiceResponse;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AppointmentDurationTest {

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private ClientService clientService;

    @Autowired
    private ServiceOfferingService serviceOfferingService;

    @Autowired
    private ServiceOfferingRepository serviceOfferingRepository;

    @Autowired
    private AppointmentRepository appointmentRepository;

    private Long clientId;
    private Long otherClientId;
    private Long serviceId;

    @BeforeEach
    void setUp() {
        clientId =
                clientService
                        .create(new ClientRequest("Dora Duração", "11966665555", null, null))
                        .id();
        otherClientId =
                clientService
                        .create(new ClientRequest("Eva Encaixe", "11966665556", null, null))
                        .id();
        ServiceResponse created =
                serviceOfferingService.create(
                        new ServiceRequest(
                                "Serviço sem duração fixa " + System.nanoTime(),
                                null,
                                null,
                                new BigDecimal("80.00"),
                                true));
        serviceId = created.id();
        assertThat(created.durationMinutes()).isNull();
    }

    @Test
    void createUsesRequestedDurationNotServiceSuggestion() {
        ServiceOffering service = serviceOfferingRepository.findById(serviceId).orElseThrow();
        service.setDurationMinutes(120);
        serviceOfferingRepository.save(service);

        LocalDateTime start = LocalDateTime.of(2032, 8, 1, 10, 0);
        AppointmentResponse created =
                appointmentService.create(
                        new AppointmentRequest(clientId, serviceId, start, null, 40));

        assertThat(created.durationMinutes()).isEqualTo(40);
        assertThat(created.endsAt()).isEqualTo(start.plusMinutes(40));
    }

    @Test
    void shorterAppointmentLeavesRoomForEncaixe() {
        LocalDateTime start = LocalDateTime.of(2032, 8, 2, 9, 0);
        appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null, 45));

        AppointmentResponse encaixe =
                appointmentService.create(
                        new AppointmentRequest(
                                otherClientId, serviceId, start.plusMinutes(45), null, 30));

        assertThat(encaixe.startsAt()).isEqualTo(start.plusMinutes(45));
        assertThat(encaixe.endsAt()).isEqualTo(start.plusMinutes(75));
    }

    @Test
    void omittedDurationFallsBackToServiceSuggestionThenDefault() {
        LocalDateTime start = LocalDateTime.of(2032, 8, 3, 11, 0);
        AppointmentResponse withoutSuggestion =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));
        assertThat(withoutSuggestion.durationMinutes())
                .isEqualTo(AppointmentService.DEFAULT_DURATION_MINUTES);

        ServiceOffering service = serviceOfferingRepository.findById(serviceId).orElseThrow();
        service.setDurationMinutes(90);
        serviceOfferingRepository.save(service);

        AppointmentResponse withSuggestion =
                appointmentService.create(
                        new AppointmentRequest(
                                otherClientId, serviceId, start.plusHours(3), null));
        assertThat(withSuggestion.durationMinutes()).isEqualTo(90);
    }

    @Test
    void updateWithoutDurationKeepsStoredEndsAt() {
        LocalDateTime start = LocalDateTime.of(2032, 8, 4, 14, 0);
        AppointmentResponse created =
                appointmentService.create(
                        new AppointmentRequest(clientId, serviceId, start, "obs", 35));

        AppointmentResponse updated =
                appointmentService.update(
                        created.id(),
                        new AppointmentRequest(clientId, serviceId, start, "nova obs"));

        assertThat(updated.endsAt()).isEqualTo(start.plusMinutes(35));
        assertThat(updated.durationMinutes()).isEqualTo(35);
        assertThat(updated.notes()).isEqualTo("nova obs");
    }

    @Test
    void existingStoredWindowIsNotRewrittenWhenServiceSuggestionChanges() {
        LocalDateTime start = LocalDateTime.of(2032, 8, 5, 8, 0);
        AppointmentResponse created =
                appointmentService.create(
                        new AppointmentRequest(clientId, serviceId, start, null, 50));

        ServiceOffering service = serviceOfferingRepository.findById(serviceId).orElseThrow();
        service.setDurationMinutes(180);
        serviceOfferingRepository.save(service);

        Appointment stored = appointmentRepository.findById(created.id()).orElseThrow();
        assertThat(stored.getEndsAt()).isEqualTo(start.plusMinutes(50));

        ConflictCheckResponse check =
                appointmentService.checkConflict(
                        new ConflictCheckRequest(
                                serviceId, start.plusMinutes(50), null, 30));
        assertThat(check.conflict()).isFalse();
        assertThat(check.durationMinutes()).isEqualTo(30);
    }

    @Test
    void batchUsesPerSlotDuration() {
        LocalDateTime first = LocalDateTime.of(2032, 8, 6, 10, 0);
        LocalDateTime second = LocalDateTime.of(2032, 8, 6, 10, 40);

        BatchAppointmentResponse batch =
                appointmentService.createBatch(
                        new BatchAppointmentRequest(
                                clientId,
                                null,
                                false,
                                List.of(
                                        new BatchAppointmentSlotRequest(serviceId, first, null, 40),
                                        new BatchAppointmentSlotRequest(
                                                serviceId, second, null, 25))));

        assertThat(batch.appointments()).hasSize(2);
        assertThat(batch.appointments().get(0).durationMinutes()).isEqualTo(40);
        assertThat(batch.appointments().get(1).startsAt()).isEqualTo(second);
        assertThat(batch.appointments().get(1).durationMinutes()).isEqualTo(25);
    }
}

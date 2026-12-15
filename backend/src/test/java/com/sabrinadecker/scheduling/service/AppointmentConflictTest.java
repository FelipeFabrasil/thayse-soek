package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sabrinadecker.scheduling.domain.AppointmentStatus;
import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.AppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckResponse;
import com.sabrinadecker.scheduling.web.dto.ServiceResponse;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class AppointmentConflictTest {

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private ClientService clientService;

    @Autowired
    private ServiceOfferingService serviceOfferingService;

    private Long clientId;
    private Long otherClientId;
    private Long serviceId;
    private int durationMinutes;

    @BeforeEach
    void setUp() {
        clientId =
                clientService.create(new ClientRequest("Ana Silva", "11999990001", null, null)).id();
        otherClientId =
                clientService
                        .create(new ClientRequest("Beatriz Costa", "11999990002", null, null))
                        .id();
        List<ServiceResponse> services = serviceOfferingService.list();
        assertThat(services).isNotEmpty();
        ServiceResponse service = services.get(0);
        serviceId = service.id();
        durationMinutes = service.durationMinutes();
    }

    @Test
    void blocksOverlappingCreateUsingServiceDuration() {
        LocalDateTime start = LocalDateTime.of(2030, 5, 10, 10, 0);
        appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));

        LocalDateTime overlapStart = start.plusMinutes(Math.max(15, durationMinutes / 2));
        assertThatThrownBy(
                        () ->
                                appointmentService.create(
                                        new AppointmentRequest(
                                                otherClientId, serviceId, overlapStart, null)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            ResponseStatusException rse = (ResponseStatusException) ex;
                            assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(rse.getReason()).contains("Conflito de horário");
                        });
    }

    @Test
    void allowsBackToBackAppointments() {
        LocalDateTime start = LocalDateTime.of(2030, 5, 11, 9, 0);
        AppointmentResponse first =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));

        AppointmentResponse second =
                appointmentService.create(
                        new AppointmentRequest(otherClientId, serviceId, first.endsAt(), null));

        assertThat(second.startsAt()).isEqualTo(first.endsAt());
        assertThat(second.status()).isEqualTo(AppointmentStatus.SCHEDULED);
    }

    @Test
    void allowsUpdateWithoutSelfConflict() {
        LocalDateTime start = LocalDateTime.of(2030, 5, 12, 14, 0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));

        AppointmentResponse updated =
                appointmentService.update(
                        created.id(),
                        new AppointmentRequest(clientId, serviceId, start.plusMinutes(30), "obs"));

        assertThat(updated.startsAt()).isEqualTo(start.plusMinutes(30));
        assertThat(updated.notes()).isEqualTo("obs");
    }

    @Test
    void cancelledDoesNotBlockNewBooking() {
        LocalDateTime start = LocalDateTime.of(2030, 5, 13, 11, 0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));
        appointmentService.cancel(created.id());

        AppointmentResponse replacement =
                appointmentService.create(
                        new AppointmentRequest(otherClientId, serviceId, start, null));

        assertThat(replacement.status()).isEqualTo(AppointmentStatus.SCHEDULED);
    }

    @Test
    void cancelledRemainsInAgendaList() {
        LocalDateTime start = LocalDateTime.of(2030, 5, 15, 9, 0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));
        AppointmentResponse cancelled = appointmentService.cancel(created.id());

        assertThat(cancelled.status()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(appointmentService.list())
                .extracting(AppointmentResponse::id)
                .contains(created.id());
        assertThat(appointmentService.get(created.id()).status())
                .isEqualTo(AppointmentStatus.CANCELLED);
    }

    @Test
    void deleteRemovesFromAgendaAndFreesSlot() {
        LocalDateTime start = LocalDateTime.of(2030, 5, 16, 10, 0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));

        appointmentService.delete(created.id());

        assertThat(appointmentService.list())
                .extracting(AppointmentResponse::id)
                .doesNotContain(created.id());
        assertThatThrownBy(() -> appointmentService.get(created.id()))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex ->
                                assertThat(((ResponseStatusException) ex).getStatusCode())
                                        .isEqualTo(HttpStatus.NOT_FOUND));

        AppointmentResponse replacement =
                appointmentService.create(
                        new AppointmentRequest(otherClientId, serviceId, start, null));
        assertThat(replacement.status()).isEqualTo(AppointmentStatus.SCHEDULED);
    }

    @Test
    void checkConflictReportsOverlapBeforeSave() {
        LocalDateTime start = LocalDateTime.of(2030, 5, 14, 16, 0);
        appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));

        ConflictCheckResponse check =
                appointmentService.checkConflict(
                        new ConflictCheckRequest(serviceId, start.plusMinutes(10), null));

        assertThat(check.conflict()).isTrue();
        assertThat(check.durationMinutes()).isEqualTo(durationMinutes);
        assertThat(check.overlapping()).isNotEmpty();
        assertThat(check.message()).contains("Conflito");
    }
}

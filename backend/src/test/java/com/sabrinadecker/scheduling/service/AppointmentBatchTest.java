package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.AppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentSlotRequest;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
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
class AppointmentBatchTest {

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private ClientService clientService;

    @Autowired
    private ServiceOfferingService serviceOfferingService;

    private Long clientId;
    private Long serviceId;
    private int durationMinutes;

    @BeforeEach
    void setUp() {
        clientId =
                clientService
                        .create(new ClientRequest("Aline Batch", "11977776666", null, null))
                        .id();
        List<ServiceResponse> services = serviceOfferingService.list();
        assertThat(services).isNotEmpty();
        ServiceResponse service = services.get(0);
        serviceId = service.id();
        durationMinutes = service.durationMinutes();
    }

    @Test
    void createsMultipleSlotsAndSendsStubConfirmation() {
        LocalDateTime first = LocalDateTime.of(2031, 3, 7, 15, 0);
        LocalDateTime second = LocalDateTime.of(2031, 3, 14, 17, 0);
        LocalDateTime third = LocalDateTime.of(2031, 3, 23, 9, 30);

        BatchAppointmentResponse batch =
                appointmentService.createBatch(
                        new BatchAppointmentRequest(
                                clientId,
                                "mês de março",
                                true,
                                List.of(
                                        new BatchAppointmentSlotRequest(serviceId, first, null),
                                        new BatchAppointmentSlotRequest(serviceId, second, null),
                                        new BatchAppointmentSlotRequest(serviceId, third, null))));

        assertThat(batch.appointments()).hasSize(3);
        assertThat(batch.appointments())
                .extracting(AppointmentResponse::startsAt)
                .containsExactly(first, second, third);
        assertThat(batch.appointments())
                .allSatisfy(a -> assertThat(a.notes()).isEqualTo("mês de março"));

        assertThat(batch.confirmation()).isNotNull();
        assertThat(batch.confirmation().sent()).isTrue();
        assertThat(batch.confirmation().mode()).isEqualTo("stub");
        assertThat(batch.confirmation().message()).contains("Aline Batch");
        assertThat(batch.confirmation().message()).contains("07/03/2031 às 15:00");
        assertThat(batch.confirmation().message()).contains("14/03/2031 às 17:00");
        assertThat(batch.confirmation().message()).contains("23/03/2031 às 09:30");
        assertThat(batch.confirmation().appointmentIds()).hasSize(3);

        // 24h reminders still available — none sent yet
        assertThat(batch.appointments())
                .allSatisfy(a -> assertThat(a.reminderSentAt()).isNull());
    }

    @Test
    void blocksIntraBatchOverlap() {
        LocalDateTime start = LocalDateTime.of(2031, 4, 10, 10, 0);
        LocalDateTime overlap = start.plusMinutes(Math.max(15, durationMinutes / 2));

        assertThatThrownBy(
                        () ->
                                appointmentService.createBatch(
                                        new BatchAppointmentRequest(
                                                clientId,
                                                null,
                                                true,
                                                List.of(
                                                        new BatchAppointmentSlotRequest(
                                                                serviceId, start, null),
                                                        new BatchAppointmentSlotRequest(
                                                                serviceId, overlap, null)))))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            ResponseStatusException rse = (ResponseStatusException) ex;
                            assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(rse.getReason()).contains("lote");
                        });
    }

    @Test
    void blocksConflictWithExistingAppointment() {
        LocalDateTime start = LocalDateTime.of(2031, 5, 10, 10, 0);
        appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));

        assertThatThrownBy(
                        () ->
                                appointmentService.createBatch(
                                        new BatchAppointmentRequest(
                                                clientId,
                                                null,
                                                false,
                                                List.of(
                                                        new BatchAppointmentSlotRequest(
                                                                serviceId,
                                                                start.plusMinutes(10),
                                                                null)))))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            ResponseStatusException rse = (ResponseStatusException) ex;
                            assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(rse.getReason()).contains("Conflito de horário");
                        });
    }

    @Test
    void canSkipWhatsAppConfirmationAndPreviewAgenda() {
        LocalDateTime start = LocalDateTime.of(2031, 6, 1, 11, 0);
        BatchAppointmentResponse batch =
                appointmentService.createBatch(
                        new BatchAppointmentRequest(
                                clientId,
                                null,
                                false,
                                List.of(new BatchAppointmentSlotRequest(serviceId, start, null))));

        assertThat(batch.appointments()).hasSize(1);
        assertThat(batch.confirmation()).isNotNull();
        assertThat(batch.confirmation().sent()).isFalse();
        assertThat(batch.confirmation().mode()).isEqualTo("preview");
        assertThat(batch.confirmation().message()).contains("Aline Batch");
        assertThat(batch.confirmation().message()).contains("01/06/2031 às 11:00");
        assertThat(batch.appointments())
                .allSatisfy(a -> assertThat(a.reminderSentAt()).isNull());
    }

    @Test
    void sendAgendaAfterSaveUsesStubWithoutTouchingReminders() {
        LocalDateTime first = LocalDateTime.of(2031, 7, 2, 14, 0);
        LocalDateTime second = LocalDateTime.of(2031, 7, 9, 16, 30);

        BatchAppointmentResponse batch =
                appointmentService.createBatch(
                        new BatchAppointmentRequest(
                                clientId,
                                null,
                                false,
                                List.of(
                                        new BatchAppointmentSlotRequest(serviceId, first, null),
                                        new BatchAppointmentSlotRequest(serviceId, second, null))));

        List<Long> ids =
                batch.appointments().stream().map(AppointmentResponse::id).toList();

        var confirmation = appointmentService.sendAgenda(ids);
        assertThat(confirmation.sent()).isTrue();
        assertThat(confirmation.mode()).isEqualTo("stub");
        assertThat(confirmation.message()).contains("02/07/2031 às 14:00");
        assertThat(confirmation.message()).contains("09/07/2031 às 16:30");
        assertThat(confirmation.appointmentIds()).containsExactlyElementsOf(ids);

        for (Long id : ids) {
            assertThat(appointmentService.get(id).reminderSentAt()).isNull();
        }
    }
}

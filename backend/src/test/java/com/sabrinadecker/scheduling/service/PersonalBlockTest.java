package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.AppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentSlotRequest;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckResponse;
import com.sabrinadecker.scheduling.web.dto.PersonalBlockRequest;
import com.sabrinadecker.scheduling.web.dto.PersonalBlockResponse;
import com.sabrinadecker.scheduling.web.dto.ServiceResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
class PersonalBlockTest {

    @Autowired
    private PersonalBlockService personalBlockService;

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private ClientService clientService;

    @Autowired
    private ServiceOfferingService serviceOfferingService;

    private Long clientId;
    private Long serviceId;

    @BeforeEach
    void setUp() {
        clientId =
                clientService
                        .create(new ClientRequest("Carla Bloqueio", "11988880001", null, null))
                        .id();
        List<ServiceResponse> services = serviceOfferingService.list();
        assertThat(services).isNotEmpty();
        serviceId = services.get(0).id();
    }

    @Test
    void fullDayBlockPreventsBookingThatDay() {
        LocalDate date = LocalDate.of(2027, 1, 15);
        PersonalBlockResponse block =
                personalBlockService.create(
                        new PersonalBlockRequest(date, true, null, null, "Consulta médica"));

        assertThat(block.allDay()).isTrue();
        assertThat(block.reason()).isEqualTo("Consulta médica");
        assertThat(personalBlockService.list()).extracting(PersonalBlockResponse::id).contains(block.id());

        LocalDateTime start = date.atTime(10, 0);
        assertThatThrownBy(
                        () ->
                                appointmentService.create(
                                        new AppointmentRequest(clientId, serviceId, start, null)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            ResponseStatusException rse = (ResponseStatusException) ex;
                            assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(rse.getReason()).contains("Agenda pessoal");
                            assertThat(rse.getReason()).contains("Consulta médica");
                        });

        ConflictCheckResponse check =
                appointmentService.checkConflict(new ConflictCheckRequest(serviceId, start, null));
        assertThat(check.conflict()).isTrue();
        assertThat(check.message()).contains("bloqueado");
    }

    @Test
    void deletingBlockReleasesTheDay() {
        LocalDate date = LocalDate.of(2027, 1, 16);
        PersonalBlockResponse block =
                personalBlockService.create(
                        new PersonalBlockRequest(date, true, null, null, "Pessoal"));

        personalBlockService.delete(block.id());

        AppointmentResponse created =
                appointmentService.create(
                        new AppointmentRequest(clientId, serviceId, date.atTime(9, 0), null));
        assertThat(created.startsAt()).isEqualTo(date.atTime(9, 0));
    }

    @Test
    void chosenMorningRangeBlocksOnlyThatInterval() {
        LocalDate date = LocalDate.of(2027, 1, 22);
        personalBlockService.create(
                new PersonalBlockRequest(
                        date, false, LocalTime.of(8, 0), LocalTime.of(10, 0), "Compromisso"));

        assertThatThrownBy(
                        () ->
                                appointmentService.create(
                                        new AppointmentRequest(
                                                clientId, serviceId, date.atTime(9, 0), null, 60)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            ResponseStatusException rse = (ResponseStatusException) ex;
                            assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(rse.getReason()).contains("08:00");
                            assertThat(rse.getReason()).contains("10:00");
                        });

        AppointmentResponse after =
                appointmentService.create(
                        new AppointmentRequest(
                                clientId, serviceId, date.atTime(10, 30), null, 60));
        assertThat(after.startsAt().toLocalTime()).isEqualTo(LocalTime.of(10, 30));
    }

    @Test
    void timedBlockAllowsSlotsOutsideTheRange() {
        LocalDate date = LocalDate.of(2027, 1, 18);
        personalBlockService.create(
                new PersonalBlockRequest(
                        date, false, LocalTime.of(14, 0), LocalTime.of(16, 0), "Consulta"));

        AppointmentResponse morning =
                appointmentService.create(
                        new AppointmentRequest(clientId, serviceId, date.atTime(9, 0), null));
        assertThat(morning.startsAt().toLocalTime()).isEqualTo(LocalTime.of(9, 0));

        assertThatThrownBy(
                        () ->
                                appointmentService.create(
                                        new AppointmentRequest(
                                                clientId, serviceId, date.atTime(14, 30), null)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex ->
                                assertThat(((ResponseStatusException) ex).getStatusCode())
                                        .isEqualTo(HttpStatus.CONFLICT));

        // Duration informed on the booking, not the service suggestion, decides the overlap.
        assertThatThrownBy(
                        () ->
                                appointmentService.create(
                                        new AppointmentRequest(
                                                clientId,
                                                serviceId,
                                                date.atTime(13, 0),
                                                null,
                                                90)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex ->
                                assertThat(((ResponseStatusException) ex).getStatusCode())
                                        .isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void cannotBlockWhenAppointmentAlreadyExists() {
        LocalDate date = LocalDate.of(2027, 1, 19);
        appointmentService.create(
                new AppointmentRequest(clientId, serviceId, date.atTime(11, 0), null));

        assertThatThrownBy(
                        () ->
                                personalBlockService.create(
                                        new PersonalBlockRequest(
                                                date, true, null, null, "Consulta médica")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex -> {
                            ResponseStatusException rse = (ResponseStatusException) ex;
                            assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                            assertThat(rse.getReason()).contains("já existe atendimento");
                        });
    }

    @Test
    void batchCreateRespectsPersonalBlock() {
        LocalDate date = LocalDate.of(2027, 1, 20);
        personalBlockService.create(
                new PersonalBlockRequest(date, true, null, null, "Consulta médica"));

        assertThatThrownBy(
                        () ->
                                appointmentService.createBatch(
                                        new BatchAppointmentRequest(
                                                clientId,
                                                null,
                                                false,
                                                List.of(
                                                        new BatchAppointmentSlotRequest(
                                                                serviceId, date.atTime(10, 0), null)))))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex ->
                                assertThat(((ResponseStatusException) ex).getReason())
                                        .contains("Agenda pessoal"));
    }

    @Test
    void cannotMoveAppointmentOntoBlockedDay() {
        LocalDate open = LocalDate.of(2027, 1, 21);
        LocalDate blocked = LocalDate.of(2027, 1, 22);
        AppointmentResponse created =
                appointmentService.create(
                        new AppointmentRequest(clientId, serviceId, open.atTime(10, 0), null));
        personalBlockService.create(
                new PersonalBlockRequest(blocked, true, null, null, "Consulta médica"));

        assertThatThrownBy(
                        () ->
                                appointmentService.update(
                                        created.id(),
                                        new AppointmentRequest(
                                                clientId, serviceId, blocked.atTime(10, 0), null)))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(
                        ex ->
                                assertThat(((ResponseStatusException) ex).getStatusCode())
                                        .isEqualTo(HttpStatus.CONFLICT));
    }
}

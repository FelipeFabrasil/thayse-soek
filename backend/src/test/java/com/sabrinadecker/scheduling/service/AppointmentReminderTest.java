package com.sabrinadecker.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sabrinadecker.scheduling.domain.Appointment;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.AppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.ClientRequest;
import com.sabrinadecker.scheduling.web.dto.ReminderResponse;
import com.sabrinadecker.scheduling.web.dto.ServiceResponse;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
class AppointmentReminderTest {

    private static final ZoneId APP_ZONE = ZoneId.of("America/Sao_Paulo");

    @Autowired
    private AppointmentService appointmentService;

    @Autowired
    private ClientService clientService;

    @Autowired
    private ServiceOfferingService serviceOfferingService;

    @Autowired
    private AppointmentRepository appointmentRepository;

    private Long clientId;
    private Long serviceId;

    @BeforeEach
    void setUp() {
        clientId =
                clientService
                        .create(new ClientRequest("Carla Reminder", "11988887777", null, null))
                        .id();
        List<ServiceResponse> services = serviceOfferingService.list();
        assertThat(services).isNotEmpty();
        serviceId = services.get(0).id();
    }

    @Test
    void manualReminderMarksSentAtInStubMode() {
        LocalDateTime start = LocalDateTime.now(APP_ZONE).plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));
        assertThat(created.reminderSentAt()).isNull();

        ReminderResponse reminder = appointmentService.sendReminder(created.id());
        assertThat(reminder.sent()).isTrue();
        assertThat(reminder.mode()).isEqualTo("stub");
        assertThat(reminder.message()).contains("Carla Reminder");
        assertThat(reminder.message()).contains("às");

        AppointmentResponse after = appointmentService.get(created.id());
        assertThat(after.reminderSentAt()).isNotNull();
    }

    @Test
    void automaticRemindersSendOnceInsideWindow() {
        LocalDateTime start = LocalDateTime.now(APP_ZONE).plusHours(6).withSecond(0).withNano(0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, "auto"));

        List<ReminderResponse> first = appointmentService.sendDueReminders(24);
        assertThat(first).extracting(ReminderResponse::appointmentId).contains(created.id());
        assertThat(first.stream().filter(r -> r.appointmentId().equals(created.id())).findFirst())
                .isPresent()
                .get()
                .extracting(ReminderResponse::sent, ReminderResponse::mode)
                .containsExactly(true, "stub");

        List<ReminderResponse> second = appointmentService.sendDueReminders(24);
        assertThat(second).extracting(ReminderResponse::appointmentId).doesNotContain(created.id());
    }

    @Test
    void automaticRemindersSkipOutsideWindow() {
        LocalDateTime start = LocalDateTime.now(APP_ZONE).plusHours(48).withSecond(0).withNano(0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));

        List<ReminderResponse> results = appointmentService.sendDueReminders(24);
        assertThat(results).extracting(ReminderResponse::appointmentId).doesNotContain(created.id());

        Appointment stored = appointmentRepository.findById(created.id()).orElseThrow();
        assertThat(stored.getReminderSentAt()).isNull();
    }

    @Test
    void rescheduleClearsReminderSentAt() {
        LocalDateTime start = LocalDateTime.now(APP_ZONE).plusDays(1).withHour(11).withMinute(0).withSecond(0).withNano(0);
        AppointmentResponse created =
                appointmentService.create(new AppointmentRequest(clientId, serviceId, start, null));
        appointmentService.sendReminder(created.id());
        assertThat(appointmentService.get(created.id()).reminderSentAt()).isNotNull();

        LocalDateTime moved = start.plusDays(1);
        AppointmentResponse updated =
                appointmentService.update(
                        created.id(), new AppointmentRequest(clientId, serviceId, moved, null));
        assertThat(updated.reminderSentAt()).isNull();
    }
}

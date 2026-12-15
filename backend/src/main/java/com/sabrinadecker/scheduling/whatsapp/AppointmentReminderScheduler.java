package com.sabrinadecker.scheduling.whatsapp;

import com.sabrinadecker.scheduling.config.ReminderProperties;
import com.sabrinadecker.scheduling.service.AppointmentService;
import com.sabrinadecker.scheduling.web.dto.ReminderResponse;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AppointmentReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(AppointmentReminderScheduler.class);

    private final AppointmentService appointmentService;
    private final ReminderProperties reminderProperties;
    private final EvolutionProperties evolutionProperties;

    public AppointmentReminderScheduler(
            AppointmentService appointmentService,
            ReminderProperties reminderProperties,
            EvolutionProperties evolutionProperties) {
        this.appointmentService = appointmentService;
        this.reminderProperties = reminderProperties;
        this.evolutionProperties = evolutionProperties;
    }

    @Scheduled(fixedDelayString = "${app.reminders.check-interval-ms:300000}")
    public void sendDueReminders() {
        int hoursBefore = Math.max(1, reminderProperties.getHoursBefore());
        if (!evolutionProperties.isConfigured()) {
            log.debug(
                    "Lembretes automáticos: Evolution desabilitada/sem config — processando em modo stub ({}h antes)",
                    hoursBefore);
        }

        List<ReminderResponse> results = appointmentService.sendDueReminders(hoursBefore);
        if (results.isEmpty()) {
            return;
        }

        long ok = results.stream().filter(ReminderResponse::sent).count();
        log.info(
                "Lembretes automáticos: {} processado(s), {} ok (janela {}h)",
                results.size(),
                ok,
                hoursBefore);
        for (ReminderResponse result : results) {
            if (!result.sent()) {
                log.warn(
                        "Lembrete automático falhou para agendamento {}: mode={} detail={}",
                        result.appointmentId(),
                        result.mode(),
                        result.detail());
            }
        }
    }
}

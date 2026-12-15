package com.sabrinadecker.scheduling.web;

import com.sabrinadecker.scheduling.service.AppointmentService;
import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.AppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckResponse;
import com.sabrinadecker.scheduling.web.dto.BatchConfirmationResponse;
import com.sabrinadecker.scheduling.web.dto.ReminderResponse;
import com.sabrinadecker.scheduling.web.dto.SendAgendaRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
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
@RequestMapping("/api/appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @GetMapping
    public List<AppointmentResponse> list() {
        return appointmentService.list();
    }

    @PostMapping("/check-conflict")
    public ConflictCheckResponse checkConflict(@Valid @RequestBody ConflictCheckRequest request) {
        return appointmentService.checkConflict(request);
    }

    @PostMapping("/batch")
    @ResponseStatus(HttpStatus.CREATED)
    public BatchAppointmentResponse createBatch(@Valid @RequestBody BatchAppointmentRequest request) {
        return appointmentService.createBatch(request);
    }

    @PostMapping("/send-agenda")
    public BatchConfirmationResponse sendAgenda(@Valid @RequestBody SendAgendaRequest request) {
        return appointmentService.sendAgenda(request.appointmentIds());
    }

    @GetMapping("/{id}")
    public AppointmentResponse get(@PathVariable Long id) {
        return appointmentService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AppointmentResponse create(@Valid @RequestBody AppointmentRequest request) {
        return appointmentService.create(request);
    }

    @PutMapping("/{id}")
    public AppointmentResponse update(
            @PathVariable Long id, @Valid @RequestBody AppointmentRequest request) {
        return appointmentService.update(id, request);
    }

    @PostMapping("/{id}/cancel")
    public AppointmentResponse cancel(@PathVariable Long id) {
        return appointmentService.cancel(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        appointmentService.delete(id);
    }

    @PostMapping("/{id}/send-reminder")
    public ReminderResponse sendReminder(@PathVariable Long id) {
        return appointmentService.sendReminder(id);
    }
}

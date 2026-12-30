package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.Appointment;
import com.sabrinadecker.scheduling.domain.AppointmentStatus;
import com.sabrinadecker.scheduling.domain.Client;
import com.sabrinadecker.scheduling.domain.PersonalBlock;
import com.sabrinadecker.scheduling.domain.ServiceOffering;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.repository.PersonalBlockRepository;
import com.sabrinadecker.scheduling.repository.ServiceOfferingRepository;
import com.sabrinadecker.scheduling.web.dto.AppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.AppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentRequest;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentResponse;
import com.sabrinadecker.scheduling.web.dto.BatchAppointmentSlotRequest;
import com.sabrinadecker.scheduling.web.dto.BatchConfirmationResponse;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckRequest;
import com.sabrinadecker.scheduling.web.dto.ConflictCheckResponse;
import com.sabrinadecker.scheduling.web.dto.ReminderResponse;
import com.sabrinadecker.scheduling.whatsapp.EvolutionWhatsAppClient;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);
    private static final ZoneId APP_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DISPLAY =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<AppointmentStatus> INACTIVE =
            List.of(AppointmentStatus.CANCELLED);
    static final int DEFAULT_DURATION_MINUTES = 60;
    static final int MIN_DURATION_MINUTES = 15;
    static final int MAX_DURATION_MINUTES = 720;

    private final AppointmentRepository appointmentRepository;
    private final PersonalBlockRepository personalBlockRepository;
    private final ClientService clientService;
    private final ServiceOfferingRepository serviceOfferingRepository;
    private final EvolutionWhatsAppClient whatsAppClient;

    public AppointmentService(
            AppointmentRepository appointmentRepository,
            PersonalBlockRepository personalBlockRepository,
            ClientService clientService,
            ServiceOfferingRepository serviceOfferingRepository,
            EvolutionWhatsAppClient whatsAppClient) {
        this.appointmentRepository = appointmentRepository;
        this.personalBlockRepository = personalBlockRepository;
        this.clientService = clientService;
        this.serviceOfferingRepository = serviceOfferingRepository;
        this.whatsAppClient = whatsAppClient;
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> list() {
        return appointmentRepository.findAllWithDetails().stream()
                .map(AppointmentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AppointmentResponse get(Long id) {
        return AppointmentResponse.from(findOrThrow(id));
    }

    @Transactional(readOnly = true)
    public ConflictCheckResponse checkConflict(ConflictCheckRequest request) {
        ServiceOffering service = findService(request.serviceId());
        LocalDateTime startsAt = request.startsAt();
        Appointment existing = null;
        if (request.durationMinutes() == null && request.excludeId() != null) {
            existing = appointmentRepository.findById(request.excludeId()).orElse(null);
        }
        int durationMinutes = resolveDuration(request.durationMinutes(), service, existing);
        LocalDateTime endsAt = startsAt.plusMinutes(durationMinutes);
        List<Appointment> overlaps = findActiveOverlaps(startsAt, endsAt, request.excludeId());
        if (!overlaps.isEmpty()) {
            Appointment first = overlaps.get(0);
            return ConflictCheckResponse.conflict(
                    startsAt,
                    endsAt,
                    durationMinutes,
                    conflictMessage(first),
                    overlaps.stream().map(AppointmentResponse::from).toList());
        }
        List<PersonalBlock> blocks = findOverlappingBlocks(startsAt, endsAt);
        if (!blocks.isEmpty()) {
            return ConflictCheckResponse.conflict(
                    startsAt,
                    endsAt,
                    durationMinutes,
                    PersonalBlockService.conflictMessage(blocks.get(0)),
                    List.of());
        }
        return ConflictCheckResponse.clear(startsAt, endsAt, durationMinutes);
    }

    @Transactional
    public AppointmentResponse create(AppointmentRequest request) {
        Client client = clientService.findEntity(request.clientId());
        ServiceOffering service = findService(request.serviceId());
        if (!service.isActive()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Serviço inativo");
        }

        LocalDateTime startsAt = request.startsAt();
        int durationMinutes = resolveDuration(request.durationMinutes(), service, null);
        LocalDateTime endsAt = startsAt.plusMinutes(durationMinutes);
        assertNoConflict(startsAt, endsAt, null);

        Appointment appointment = new Appointment();
        appointment.setClient(client);
        appointment.setService(service);
        appointment.setStartsAt(startsAt);
        appointment.setEndsAt(endsAt);
        appointment.setStatus(AppointmentStatus.SCHEDULED);
        appointment.setNotes(request.notes());
        return AppointmentResponse.from(appointmentRepository.save(appointment));
    }

    /**
     * Creates several appointments for one client in a single transaction, checking conflicts
     * against the agenda and among the batch slots themselves. Optionally sends one WhatsApp
     * confirmation summarizing every booked slot (stub when Evolution is disabled).
     */
    @Transactional
    public BatchAppointmentResponse createBatch(BatchAppointmentRequest request) {
        if (request.slots() == null || request.slots().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe ao menos um horário");
        }

        Client client = clientService.findEntity(request.clientId());
        List<PreparedSlot> prepared = prepareBatchSlots(request.slots());

        // Validate the whole lote before writing anything (DB + intra-batch overlaps).
        List<Interval> accepted = new ArrayList<>(prepared.size());
        for (PreparedSlot slot : prepared) {
            assertNoConflict(slot.startsAt(), slot.endsAt(), null);
            assertNoOverlapWithAccepted(slot, accepted);
            accepted.add(new Interval(slot.startsAt(), slot.endsAt()));
        }

        List<AppointmentResponse> created = new ArrayList<>(prepared.size());
        for (PreparedSlot slot : prepared) {
            Appointment appointment = new Appointment();
            appointment.setClient(client);
            appointment.setService(slot.service());
            appointment.setStartsAt(slot.startsAt());
            appointment.setEndsAt(slot.endsAt());
            appointment.setStatus(AppointmentStatus.SCHEDULED);
            String notes = slot.notes() != null ? slot.notes() : request.notes();
            appointment.setNotes(notes);
            created.add(AppointmentResponse.from(appointmentRepository.save(appointment)));
        }

        BatchConfirmationResponse confirmation;
        if (request.shouldSendConfirmation()) {
            confirmation = sendBatchConfirmation(client, created);
        } else {
            // Preview only — UI can show the agenda text and send on the next step.
            List<Long> ids = created.stream().map(AppointmentResponse::id).toList();
            confirmation =
                    new BatchConfirmationResponse(
                            false,
                            "preview",
                            buildBatchConfirmationMessage(client.getName(), created),
                            "Agenda salva. Envio WhatsApp pendente.",
                            ids);
        }

        return new BatchAppointmentResponse(created, confirmation);
    }

    /**
     * Sends (or stubs) one WhatsApp agenda message covering the given appointments.
     * Does not touch {@code reminderSentAt} — 24h automatic reminders stay independent.
     */
    @Transactional(readOnly = true)
    public BatchConfirmationResponse sendAgenda(List<Long> appointmentIds) {
        if (appointmentIds == null || appointmentIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe ao menos um agendamento");
        }

        List<AppointmentResponse> appointments = new ArrayList<>(appointmentIds.size());
        Long clientId = null;
        for (Long id : appointmentIds) {
            Appointment appointment = findOrThrow(id);
            if (appointment.getStatus() != AppointmentStatus.SCHEDULED) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Só é possível enviar agenda de agendamentos ativos");
            }
            if (clientId == null) {
                clientId = appointment.getClient().getId();
            } else if (!clientId.equals(appointment.getClient().getId())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Todos os horários devem ser da mesma cliente");
            }
            appointments.add(AppointmentResponse.from(appointment));
        }

        appointments.sort(Comparator.comparing(AppointmentResponse::startsAt));
        Client client = clientService.findEntity(clientId);
        return sendBatchConfirmation(client, appointments);
    }

    @Transactional
    public AppointmentResponse update(Long id, AppointmentRequest request) {
        Appointment appointment = findOrThrow(id);
        if (appointment.getStatus() == AppointmentStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Agendamento cancelado");
        }
        Client client = clientService.findEntity(request.clientId());
        ServiceOffering service = findService(request.serviceId());

        LocalDateTime startsAt = request.startsAt();
        int durationMinutes = resolveDuration(request.durationMinutes(), service, appointment);
        LocalDateTime endsAt = startsAt.plusMinutes(durationMinutes);
        assertNoConflict(startsAt, endsAt, appointment.getId());

        boolean rescheduled = !startsAt.equals(appointment.getStartsAt());
        appointment.setClient(client);
        appointment.setService(service);
        appointment.setStartsAt(startsAt);
        appointment.setEndsAt(endsAt);
        appointment.setNotes(request.notes());
        if (rescheduled) {
            // Allow a fresh automatic/manual reminder for the new slot.
            appointment.setReminderSentAt(null);
        }
        return AppointmentResponse.from(appointmentRepository.save(appointment));
    }

    @Transactional
    public AppointmentResponse cancel(Long id) {
        Appointment appointment = findOrThrow(id);
        if (appointment.getStatus() == AppointmentStatus.CANCELLED) {
            return AppointmentResponse.from(appointment);
        }
        appointment.setStatus(AppointmentStatus.CANCELLED);
        return AppointmentResponse.from(appointmentRepository.save(appointment));
    }

    /**
     * Hard-deletes an appointment so it leaves every agenda listing permanently.
     * Cancelled appointments stay visible as client history — use {@link #cancel(Long)} for that.
     */
    @Transactional
    public void delete(Long id) {
        Appointment appointment = findOrThrow(id);
        appointmentRepository.delete(appointment);
    }

    @Transactional
    public ReminderResponse sendReminder(Long id) {
        Appointment appointment = findOrThrow(id);
        if (appointment.getStatus() != AppointmentStatus.SCHEDULED) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Só é possível lembrar agendamentos ativos");
        }
        return dispatchReminder(appointment);
    }

    /**
     * Sends reminders for scheduled appointments whose start is within the next {@code hoursBefore}
     * hours and that have not been reminded yet ({@code reminderSentAt} is null).
     */
    @Transactional
    public List<ReminderResponse> sendDueReminders(int hoursBefore) {
        LocalDateTime now = LocalDateTime.now(APP_ZONE);
        LocalDateTime windowEnd = now.plusHours(Math.max(1, hoursBefore));
        List<Appointment> due =
                appointmentRepository.findDueForReminder(
                        AppointmentStatus.SCHEDULED, now, windowEnd);
        List<ReminderResponse> results = new ArrayList<>(due.size());
        for (Appointment appointment : due) {
            try {
                results.add(dispatchReminder(appointment));
            } catch (Exception ex) {
                log.error(
                        "Falha ao enviar lembrete automático do agendamento {}: {}",
                        appointment.getId(),
                        ex.getMessage());
            }
        }
        return results;
    }

    private ReminderResponse dispatchReminder(Appointment appointment) {
        String message = buildReminderMessage(appointment);
        EvolutionWhatsAppClient.SendResult result =
                whatsAppClient.sendText(appointment.getClient().getPhone(), message);
        assertWhatsAppAccepted(result);

        boolean accepted = result.sent() || "stub".equals(result.mode());
        if (accepted) {
            appointment.setReminderSentAt(Instant.now());
            appointmentRepository.save(appointment);
        }

        return new ReminderResponse(
                appointment.getId(), accepted, result.mode(), message, result.detail());
    }

    private BatchConfirmationResponse sendBatchConfirmation(
            Client client, List<AppointmentResponse> appointments) {
        String message = buildBatchConfirmationMessage(client.getName(), appointments);
        EvolutionWhatsAppClient.SendResult result = whatsAppClient.sendText(client.getPhone(), message);
        assertWhatsAppAccepted(result);
        boolean accepted = result.sent() || "stub".equals(result.mode());
        List<Long> ids = appointments.stream().map(AppointmentResponse::id).toList();
        return new BatchConfirmationResponse(
                accepted, result.mode(), message, result.detail(), ids);
    }

    /**
     * Manual agenda / reminder calls should fail loudly when WhatsApp is offline so the UI can
     * point the owner to Conta → Conectar WhatsApp. Automatic jobs catch this per appointment.
     */
    private static void assertWhatsAppAccepted(EvolutionWhatsAppClient.SendResult result) {
        if ("disconnected".equals(result.mode())) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    result.detail() != null
                            ? result.detail()
                            : EvolutionWhatsAppClient.DISCONNECTED_DETAIL);
        }
    }

    private List<PreparedSlot> prepareBatchSlots(List<BatchAppointmentSlotRequest> slots) {
        List<PreparedSlot> prepared = new ArrayList<>(slots.size());
        for (int i = 0; i < slots.size(); i++) {
            BatchAppointmentSlotRequest slot = slots.get(i);
            ServiceOffering service = findService(slot.serviceId());
            if (!service.isActive()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Serviço inativo no horário #" + (i + 1));
            }
            LocalDateTime startsAt = slot.startsAt();
            int durationMinutes = resolveDuration(slot.durationMinutes(), service, null);
            LocalDateTime endsAt = startsAt.plusMinutes(durationMinutes);
            if (!endsAt.isAfter(startsAt)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Horário de término inválido no horário #" + (i + 1));
            }
            prepared.add(new PreparedSlot(service, startsAt, endsAt, slot.notes()));
        }
        prepared.sort(Comparator.comparing(PreparedSlot::startsAt));
        return prepared;
    }

    private void assertNoOverlapWithAccepted(PreparedSlot slot, List<Interval> accepted) {
        for (Interval other : accepted) {
            if (slot.startsAt().isBefore(other.endsAt()) && slot.endsAt().isAfter(other.startsAt())) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Conflito entre horários do lote: "
                                + slot.startsAt().format(TIME_FMT)
                                + "–"
                                + slot.endsAt().format(TIME_FMT)
                                + " sobrepõe "
                                + other.startsAt().format(TIME_FMT)
                                + "–"
                                + other.endsAt().format(TIME_FMT));
            }
        }
    }

    private void assertNoConflict(LocalDateTime startsAt, LocalDateTime endsAt, Long excludeId) {
        if (!endsAt.isAfter(startsAt)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Horário de término inválido");
        }
        List<Appointment> overlaps = findActiveOverlaps(startsAt, endsAt, excludeId);
        if (!overlaps.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, conflictMessage(overlaps.get(0)));
        }
        List<PersonalBlock> blocks = findOverlappingBlocks(startsAt, endsAt);
        if (!blocks.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, PersonalBlockService.conflictMessage(blocks.get(0)));
        }
    }

    private List<PersonalBlock> findOverlappingBlocks(LocalDateTime startsAt, LocalDateTime endsAt) {
        return personalBlockRepository.findOverlapping(startsAt, endsAt);
    }

    private List<Appointment> findActiveOverlaps(
            LocalDateTime startsAt, LocalDateTime endsAt, Long excludeId) {
        return appointmentRepository.findOverlapping(startsAt, endsAt, INACTIVE).stream()
                .filter(a -> excludeId == null || !a.getId().equals(excludeId))
                .toList();
    }

    private String conflictMessage(Appointment existing) {
        return "Conflito de horário: já existe atendimento das "
                + existing.getStartsAt().format(TIME_FMT)
                + "–"
                + existing.getEndsAt().format(TIME_FMT)
                + " ("
                + existing.getClient().getName()
                + " · "
                + existing.getService().getName()
                + ")";
    }

    private String buildReminderMessage(Appointment appointment) {
        LocalDateTime startsAt = appointment.getStartsAt();
        return "Olá "
                + appointment.getClient().getName()
                + "! Lembrete do seu horário com Thayse Soek: "
                + appointment.getService().getName()
                + " em "
                + startsAt.format(DISPLAY)
                + ". Qualquer imprevisto, avise com antecedência. Até breve!";
    }

    private String buildBatchConfirmationMessage(
            String clientName, List<AppointmentResponse> appointments) {
        StringBuilder sb = new StringBuilder();
        sb.append("Olá ")
                .append(clientName)
                .append("! Seus horários com Thayse Soek foram confirmados:\n\n");
        for (AppointmentResponse appointment : appointments) {
            sb.append("• ")
                    .append(appointment.startsAt().format(DISPLAY))
                    .append(" — ")
                    .append(appointment.serviceName())
                    .append('\n');
        }
        sb.append('\n')
                .append(
                        """
                        🌸 AVISO IMPORTANTE

                        Queridas clientes, peço a colaboração de vocês:

                        * Cancelamento com menos de 24h: taxa de 50%.
                        * Atraso acima de 10 minutos: o atendimento pode ser cancelado, com cobrança da taxa.
                        * Pagamento após o procedimento: Pix, dinheiro, crédito ou débito.

                        Obrigada pela compreensão! ❤️
                        Thayse Soek – Lash Designer
                        """);
        return sb.toString();
    }

    private Appointment findOrThrow(Long id) {
        return appointmentRepository
                .findDetailedById(id)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Agendamento não encontrado"));
    }

    private ServiceOffering findService(Long id) {
        return serviceOfferingRepository
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado"));
    }

    /**
     * Duration for this booking: explicit value from the owner, else the stored appointment length
     * (so editing notes/service does not rewrite an existing slot), else the optional service
     * suggestion, else {@link #DEFAULT_DURATION_MINUTES}. Existing rows keep {@code startsAt}/
     * {@code endsAt} until someone updates that appointment.
     */
    static int resolveDuration(
            Integer requestedMinutes, ServiceOffering service, Appointment existing) {
        if (requestedMinutes != null) {
            return validateDuration(requestedMinutes);
        }
        if (existing != null && existing.getStartsAt() != null && existing.getEndsAt() != null) {
            long stored =
                    Duration.between(existing.getStartsAt(), existing.getEndsAt()).toMinutes();
            if (stored >= MIN_DURATION_MINUTES) {
                return (int) Math.min(stored, MAX_DURATION_MINUTES);
            }
        }
        Integer suggestion = service == null ? null : service.getDurationMinutes();
        if (suggestion != null && suggestion >= MIN_DURATION_MINUTES) {
            return Math.min(suggestion, MAX_DURATION_MINUTES);
        }
        return DEFAULT_DURATION_MINUTES;
    }

    private static int validateDuration(int minutes) {
        if (minutes < MIN_DURATION_MINUTES || minutes > MAX_DURATION_MINUTES) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Duração deve estar entre "
                            + MIN_DURATION_MINUTES
                            + " e "
                            + MAX_DURATION_MINUTES
                            + " minutos");
        }
        return minutes;
    }

    private record PreparedSlot(
            ServiceOffering service, LocalDateTime startsAt, LocalDateTime endsAt, String notes) {}

    private record Interval(LocalDateTime startsAt, LocalDateTime endsAt) {}
}

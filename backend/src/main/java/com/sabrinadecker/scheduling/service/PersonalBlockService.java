package com.sabrinadecker.scheduling.service;

import com.sabrinadecker.scheduling.domain.Appointment;
import com.sabrinadecker.scheduling.domain.AppointmentStatus;
import com.sabrinadecker.scheduling.domain.PersonalBlock;
import com.sabrinadecker.scheduling.repository.AppointmentRepository;
import com.sabrinadecker.scheduling.repository.PersonalBlockRepository;
import com.sabrinadecker.scheduling.web.dto.PersonalBlockRequest;
import com.sabrinadecker.scheduling.web.dto.PersonalBlockResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonalBlockService {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final List<AppointmentStatus> INACTIVE = List.of(AppointmentStatus.CANCELLED);

    private final PersonalBlockRepository blockRepository;
    private final AppointmentRepository appointmentRepository;

    public PersonalBlockService(
            PersonalBlockRepository blockRepository, AppointmentRepository appointmentRepository) {
        this.blockRepository = blockRepository;
        this.appointmentRepository = appointmentRepository;
    }

    @Transactional(readOnly = true)
    public List<PersonalBlockResponse> list() {
        return blockRepository.findAllByOrderByStartsAtAsc().stream()
                .map(PersonalBlockResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PersonalBlock> findOverlapping(LocalDateTime startsAt, LocalDateTime endsAt) {
        return blockRepository.findOverlapping(startsAt, endsAt);
    }

    @Transactional
    public PersonalBlockResponse create(PersonalBlockRequest request) {
        boolean allDay = request.allDay() == null || Boolean.TRUE.equals(request.allDay());
        LocalDate date = request.date();
        LocalDateTime startsAt;
        LocalDateTime endsAt;
        if (allDay) {
            startsAt = date.atStartOfDay();
            endsAt = date.plusDays(1).atStartOfDay();
        } else {
            LocalTime startTime = request.startTime();
            LocalTime endTime = request.endTime();
            if (startTime == null || endTime == null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Informe o horário de início e de fim do bloqueio");
            }
            if (!endTime.isAfter(startTime)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "O horário de fim precisa ser depois do início");
            }
            startsAt = date.atTime(startTime);
            endsAt = date.atTime(endTime);
        }

        List<PersonalBlock> overlappingBlocks = blockRepository.findOverlapping(startsAt, endsAt);
        if (!overlappingBlocks.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Já existe um bloqueio pessoal neste período: "
                            + describe(overlappingBlocks.get(0)));
        }

        List<Appointment> overlappingAppointments =
                appointmentRepository.findOverlapping(startsAt, endsAt, INACTIVE);
        if (!overlappingAppointments.isEmpty()) {
            Appointment first = overlappingAppointments.get(0);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Não dá para bloquear: já existe atendimento das "
                            + first.getStartsAt().format(TIME_FMT)
                            + "–"
                            + first.getEndsAt().format(TIME_FMT)
                            + " ("
                            + first.getClient().getName()
                            + " · "
                            + first.getService().getName()
                            + "). Cancele ou mova o horário antes.");
        }

        PersonalBlock block = new PersonalBlock();
        block.setBlockDate(date);
        block.setAllDay(allDay);
        block.setStartsAt(startsAt);
        block.setEndsAt(endsAt);
        block.setReason(blankToNull(request.reason()));
        return PersonalBlockResponse.from(blockRepository.save(block));
    }

    @Transactional
    public void delete(Long id) {
        PersonalBlock block = findOrThrow(id);
        blockRepository.delete(block);
    }

    public static String conflictMessage(PersonalBlock block) {
        String reason = block.getReason() == null || block.getReason().isBlank()
                ? ""
                : " (" + block.getReason().trim() + ")";
        if (block.isAllDay()) {
            return "Agenda pessoal: o dia "
                    + block.getBlockDate().format(DATE_FMT)
                    + " está bloqueado"
                    + reason
                    + ". Nenhuma cliente pode ser marcada neste dia.";
        }
        return "Agenda pessoal: bloqueado em "
                + block.getBlockDate().format(DATE_FMT)
                + " das "
                + block.getStartsAt().format(TIME_FMT)
                + " às "
                + block.getEndsAt().format(TIME_FMT)
                + reason
                + ". Nenhuma cliente pode ser marcada neste período.";
    }

    private static String describe(PersonalBlock block) {
        if (block.isAllDay()) {
            return block.getBlockDate().format(DATE_FMT) + " (dia inteiro)";
        }
        return block.getBlockDate().format(DATE_FMT)
                + " "
                + block.getStartsAt().format(TIME_FMT)
                + "–"
                + block.getEndsAt().format(TIME_FMT);
    }

    private PersonalBlock findOrThrow(Long id) {
        return blockRepository
                .findById(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Bloqueio pessoal não encontrado"));
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

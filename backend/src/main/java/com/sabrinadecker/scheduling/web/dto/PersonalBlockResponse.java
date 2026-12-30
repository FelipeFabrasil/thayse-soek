package com.sabrinadecker.scheduling.web.dto;

import com.sabrinadecker.scheduling.domain.PersonalBlock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public record PersonalBlockResponse(
        Long id,
        LocalDate date,
        boolean allDay,
        LocalTime startTime,
        LocalTime endTime,
        LocalDateTime startsAt,
        LocalDateTime endsAt,
        String reason,
        Instant createdAt) {

    public static PersonalBlockResponse from(PersonalBlock block) {
        LocalTime startTime = block.isAllDay() ? null : block.getStartsAt().toLocalTime();
        LocalTime endTime = block.isAllDay() ? null : block.getEndsAt().toLocalTime();
        return new PersonalBlockResponse(
                block.getId(),
                block.getBlockDate(),
                block.isAllDay(),
                startTime,
                endTime,
                block.getStartsAt(),
                block.getEndsAt(),
                block.getReason(),
                block.getCreatedAt());
    }
}

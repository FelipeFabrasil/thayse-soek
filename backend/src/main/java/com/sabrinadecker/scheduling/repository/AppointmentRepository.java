package com.sabrinadecker.scheduling.repository;

import com.sabrinadecker.scheduling.domain.Appointment;
import com.sabrinadecker.scheduling.domain.AppointmentStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByClientId(Long clientId);

    void deleteByClientId(Long clientId);

    boolean existsByServiceId(Long serviceId);

    @Query("""
            select a from Appointment a
            join fetch a.client
            join fetch a.service
            order by a.startsAt asc
            """)
    List<Appointment> findAllWithDetails();

    @Query("""
            select a from Appointment a
            join fetch a.client
            join fetch a.service
            where a.id = :id
            """)
    Optional<Appointment> findDetailedById(@Param("id") Long id);

    @Query("""
            select a from Appointment a
            join fetch a.client
            join fetch a.service
            where a.status = :status
            and a.startsAt >= :from
            and a.startsAt < :to
            order by a.startsAt asc
            """)
    List<Appointment> findByStatusAndStartsAtBetween(
            AppointmentStatus status, LocalDateTime from, LocalDateTime to);

    @Query("""
            select a from Appointment a
            join fetch a.client
            join fetch a.service
            where a.status not in :excluded
              and a.startsAt < :rangeEnd
              and a.endsAt > :rangeStart
            order by a.startsAt asc
            """)
    List<Appointment> findOverlapping(
            @Param("rangeStart") LocalDateTime rangeStart,
            @Param("rangeEnd") LocalDateTime rangeEnd,
            @Param("excluded") List<AppointmentStatus> excluded);

    @Query("""
            select count(a) > 0 from Appointment a
            where a.status not in :excluded
              and a.startsAt < :endsAt
              and a.endsAt > :startsAt
              and (:excludeId is null or a.id <> :excludeId)
            """)
    boolean hasConflict(
            @Param("startsAt") LocalDateTime startsAt,
            @Param("endsAt") LocalDateTime endsAt,
            @Param("excludeId") Long excludeId,
            @Param("excluded") List<AppointmentStatus> excluded);

    @Query("""
            select a from Appointment a
            join fetch a.client
            join fetch a.service
            where a.status = :status
              and a.reminderSentAt is null
              and a.startsAt > :now
              and a.startsAt <= :windowEnd
            order by a.startsAt asc
            """)
    List<Appointment> findDueForReminder(
            @Param("status") AppointmentStatus status,
            @Param("now") LocalDateTime now,
            @Param("windowEnd") LocalDateTime windowEnd);
}

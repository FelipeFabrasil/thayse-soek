package com.sabrinadecker.scheduling.repository;

import com.sabrinadecker.scheduling.domain.PersonalBlock;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PersonalBlockRepository extends JpaRepository<PersonalBlock, Long> {

    List<PersonalBlock> findAllByOrderByStartsAtAsc();

    @Query("""
            select b from PersonalBlock b
            where b.startsAt < :rangeEnd
              and b.endsAt > :rangeStart
            order by b.startsAt asc
            """)
    List<PersonalBlock> findOverlapping(
            @Param("rangeStart") LocalDateTime rangeStart,
            @Param("rangeEnd") LocalDateTime rangeEnd);
}

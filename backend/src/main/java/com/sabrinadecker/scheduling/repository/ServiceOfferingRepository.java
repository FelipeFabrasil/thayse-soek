package com.sabrinadecker.scheduling.repository;

import com.sabrinadecker.scheduling.domain.ServiceOffering;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServiceOfferingRepository extends JpaRepository<ServiceOffering, Long> {
    Optional<ServiceOffering> findByNameIgnoreCase(String name);
    List<ServiceOffering> findAllByOrderByNameAsc();
}

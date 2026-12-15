package com.sabrinadecker.scheduling.repository;

import com.sabrinadecker.scheduling.domain.Client;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClientRepository extends JpaRepository<Client, Long> {
    List<Client> findAllByOrderByNameAsc();
}

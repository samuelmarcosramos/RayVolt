package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, Long> {
    boolean existsByScooterIdAndStatus(Long scooterId, MaintenanceTicketStatus status);

    Optional<MaintenanceTicket> findByIdAndScooterId(Long id, Long scooterId);
}

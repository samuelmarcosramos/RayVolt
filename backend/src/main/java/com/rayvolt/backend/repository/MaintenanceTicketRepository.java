package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, Long> {
    boolean existsByScooterIdAndStatusNot(Long scooterId, MaintenanceTicketStatus status);
}

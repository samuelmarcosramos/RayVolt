package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, Long> {
    boolean existsByScooterIdAndStatusNot(Long scooterId, MaintenanceTicketStatus status);

    List<MaintenanceTicket> findByStatusOrderBySlaDeadlineAsc(MaintenanceTicketStatus status);

    List<MaintenanceTicket> findByAssignedTechnicianIdAndStatusNotOrderBySlaDeadlineAsc(
            Long assignedTechnicianId, MaintenanceTicketStatus status);
}

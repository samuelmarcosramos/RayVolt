package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, Long> {
    @Query("SELECT t.scooterId FROM MaintenanceTicket t WHERE t.id = :id")
    Optional<Long> findScooterIdById(Long id);

    @Query("SELECT t.tripId, t.damageStatus FROM MaintenanceTicket t WHERE t.tripId IN :tripIds AND t.damageStatus IS NOT NULL")
    List<Object[]> findDamageStatusesByTripIds(java.util.Collection<Long> tripIds);
    
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM MaintenanceTicket t WHERE t.id = :id")
    Optional<MaintenanceTicket> findByIdForUpdate(Long id);

    boolean existsByScooterIdAndStatusNot(Long scooterId, MaintenanceTicketStatus status);

    List<MaintenanceTicket> findByStatusNotOrderBySlaDeadlineAsc(MaintenanceTicketStatus status);

    List<MaintenanceTicket> findByAssignedTechnicianIdAndStatusNotOrderBySlaDeadlineAsc(
            Long assignedTechnicianId, MaintenanceTicketStatus status);

    List<MaintenanceTicket> findByStatusAndClosedAtGreaterThanEqual(
            MaintenanceTicketStatus status, java.time.Instant from);
}

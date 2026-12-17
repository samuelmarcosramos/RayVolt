package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.AvailableScooter;
import com.rayvolt.backend.model.ScooterStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface ScooterRepository extends JpaRepository<Scooter, Long> {
    List<Scooter> findAllByOrderByIdAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Scooter s WHERE s.id = :id")
    Optional<Scooter> findByIdForUpdate(Long id);

    long countByHubIdAndStatusNot(Long hubId, ScooterStatus status);

    @Query("""
            SELECT new com.rayvolt.backend.model.AvailableScooter(s.id, s.type, s.hubId, s.status, state.battery)
            FROM Scooter s JOIN ScooterState state ON state.scooterId = s.id
            WHERE (:hubId IS NULL OR s.hubId = :hubId)
              AND s.status = com.rayvolt.backend.model.ScooterStatus.AVAILABLE
              AND state.positionStatus = com.rayvolt.backend.model.PositionStatus.AT_HUB
              AND state.hubId = s.hubId AND state.locked = true AND state.fault = false
              AND state.battery >= :minimumBatteryPercent
              AND (:type = '' OR LOWER(s.type) = LOWER(:type))
            ORDER BY s.id
            """)
    List<AvailableScooter> findAvailable(@Param("hubId") Long hubId, @Param("type") String type,
            @Param("minimumBatteryPercent") int minimumBatteryPercent);

    long countByStatus(ScooterStatus status);

    long countByStatusNot(ScooterStatus status);
}

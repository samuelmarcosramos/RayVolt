package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.Trip;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import java.util.Optional;

public interface TripRepository extends JpaRepository<Trip, Long> {
    @Query("SELECT COUNT(t) > 0 FROM Trip t WHERE t.riderId = :riderId AND t.endedAt IS NULL AND t.cancelledAt IS NULL")
    boolean existsByRiderIdAndEndedAtIsNull(Long riderId);
    @Query("SELECT COUNT(t) > 0 FROM Trip t WHERE t.scooterId = :scooterId AND t.endedAt IS NULL AND t.cancelledAt IS NULL")
    boolean existsByScooterIdAndEndedAtIsNull(Long scooterId);

    Optional<Trip> findByRiderIdAndEndedAtIsNullAndCancelledAtIsNull(Long riderId);

    @Query("SELECT t.riderId FROM Trip t WHERE t.id = :id")
    Optional<Long> findRiderIdById(Long id);

    @Query("SELECT t.scooterId FROM Trip t WHERE t.id = :id")
    Optional<Long> findScooterIdById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Trip t WHERE t.id = :id")
    Optional<Trip> findByIdForUpdate(Long id);
}


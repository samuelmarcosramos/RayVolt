package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.Trip;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Pageable;

public interface TripRepository extends JpaRepository<Trip, Long> {
    Slice<Trip> findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(
            Long riderId, Pageable pageable);

    @Query("SELECT COUNT(t) > 0 FROM Trip t WHERE t.riderId = :riderId AND t.endedAt IS NULL AND t.cancelledAt IS NULL")
    boolean existsByRiderIdAndEndedAtIsNull(Long riderId);
    @Query("SELECT COUNT(t) > 0 FROM Trip t WHERE t.scooterId = :scooterId AND t.endedAt IS NULL AND t.cancelledAt IS NULL")
    boolean existsByScooterIdAndEndedAtIsNull(Long scooterId);

    Optional<Trip> findByRiderIdAndEndedAtIsNullAndCancelledAtIsNull(Long riderId);

    Optional<Trip> findByScooterIdAndEndedAtIsNullAndCancelledAtIsNull(Long scooterId);

    @Query("SELECT t.riderId FROM Trip t WHERE t.id = :id")
    Optional<Long> findRiderIdById(Long id);

    @Query("SELECT t.scooterId FROM Trip t WHERE t.id = :id")
    Optional<Long> findScooterIdById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Trip t WHERE t.id = :id")
    Optional<Trip> findByIdForUpdate(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Trip t WHERE t.riderId = :riderId AND t.pendingCharge > 0 ORDER BY t.endedAt ASC, t.id ASC")
    List<Trip> findPendingTripsByRiderIdForUpdate(Long riderId);

    @Query("SELECT COALESCE(SUM(t.pendingCharge), 0) FROM Trip t WHERE t.riderId = :riderId AND t.pendingCharge > 0")
    BigDecimal sumPendingChargesByRiderId(Long riderId);

    java.util.List<Trip> findByEndedAtIsNotNullAndEndedAtGreaterThanEqual(java.time.Instant from);
}


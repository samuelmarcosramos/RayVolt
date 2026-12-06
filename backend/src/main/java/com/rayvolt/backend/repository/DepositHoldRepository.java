package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.DepositHold;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import java.util.Optional;

public interface DepositHoldRepository extends JpaRepository<DepositHold, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM DepositHold h WHERE h.tripId = :tripId")
    Optional<DepositHold> findByTripIdForUpdate(Long tripId);
}

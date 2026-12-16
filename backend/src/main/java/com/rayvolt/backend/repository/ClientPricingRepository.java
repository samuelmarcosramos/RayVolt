package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.ClientPricing;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface ClientPricingRepository extends JpaRepository<ClientPricing, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ClientPricing p WHERE p.id = 1")
    Optional<ClientPricing> findCurrentForUpdate();
}

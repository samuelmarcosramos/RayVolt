package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.Trip;
import java.math.BigDecimal;
import java.time.Instant;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface BillingRepository extends Repository<Trip, Long> {
    interface Totals {
        BigDecimal getKmRidden();
        BigDecimal getAmountOwed();
    }

    @Query(value = """
            SELECT COALESCE(SUM(CAST(km_ridden AS NUMERIC(24,6))), 0) AS kmRidden,
                   COALESCE(SUM(ROUND(CAST(km_ridden AS NUMERIC(24,6)) * client_price_per_km, 2)), 0) AS amountOwed
            FROM trips
            WHERE ended_at >= :start AND ended_at < :end AND cancelled_at IS NULL
            """, nativeQuery = true)
    Totals totals(Instant start, Instant end);
}

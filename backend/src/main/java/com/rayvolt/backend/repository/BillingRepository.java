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

    interface GroupTotals extends Totals {
        Long getHubId();
        String getHubName();
        String getRiderCategory();
        String getScooterType();
    }

    @Query(value = """
            SELECT t.start_hub_id AS hubId, h.name AS hubName,
                   COALESCE(r.category, 'UNKNOWN') AS riderCategory, LOWER(s.type) AS scooterType,
                   COALESCE(SUM(CAST(t.km_ridden AS NUMERIC(24,6))), 0) AS kmRidden,
                   COALESCE(SUM(ROUND(CAST(t.km_ridden AS NUMERIC(24,6)) * t.client_price_per_km, 2)), 0) AS amountOwed
            FROM trips t
            LEFT JOIN hubs h ON h.id = t.start_hub_id
            LEFT JOIN trip_riders r ON r.id = t.rider_id
            JOIN scooters s ON s.id = t.scooter_id
            WHERE t.ended_at >= :start AND t.ended_at < :end AND t.cancelled_at IS NULL
            GROUP BY t.start_hub_id, h.name, r.category, LOWER(s.type)
            """, nativeQuery = true)
    java.util.List<GroupTotals> breakdown(Instant start, Instant end);
}

package com.rayvolt.backend.dto;

import com.rayvolt.backend.model.KpiPeriod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record BusinessKpisResponse(
        KpiPeriod period,
        long totalTrips,
        List<DailyTripCount> tripsPerDay,
        List<HubTripCount> tripsPerHub,
        FleetUsageKpi fleetUsage,
        List<PenaltyKpi> penalties,
        SlaKpi sla
) {
    public record DailyTripCount(LocalDate date, long count) { }

    public record HubTripCount(Long hubId, String hubName, long count) { }

    public record FleetUsageKpi(long inUseCount, long activeFleetCount, double usageShare) { }

    public record PenaltyKpi(String type, long count, BigDecimal totalAmount) { }

    public record SlaKpi(long onTimeCount, long closedCount, Double complianceRate) { }
}
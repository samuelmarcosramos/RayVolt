package com.rayvolt.backend.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import com.rayvolt.backend.model.KpiPeriod;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(description = "Business KPIs of one period; usageShare and complianceRate are between 0 and 1", example = """
        {"period": "LAST_7_DAYS", "totalTrips": 42, "tripsPerDay": [{"date": "2026-12-16", "count": 7}], "tripsPerHub": [{"hubId": 1, "hubName": "Main Gate", "count": 18}], "fleetUsage": {"inUseCount": 3, "activeFleetCount": 20, "usageShare": 0.15}, "penalties": [{"type": "overtime", "count": 4, "totalAmount": 6.50}], "sla": {"onTimeCount": 9, "closedCount": 10, "complianceRate": 0.9}}""")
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
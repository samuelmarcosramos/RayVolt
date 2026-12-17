package com.rayvolt.backend.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.rayvolt.backend.model.SpeedingCharge;

public record TripHistoryResponse(
        Long id,
        Long scooterId,
        Instant startedAt,
        Instant endedAt,
        Long startHubId,
        String startHubName,
        Long endHubId,
        String endHubName,
        long durationMinutes,
        double kmRidden,
        BigDecimal totalCharged,
        String damageStatus,
        List<TripChargeDto> charges,
        List<SpeedingCharge> speedingCharges
) {
}
package com.rayvolt.backend.dto;

import java.math.BigDecimal;

public record TripChargeDto(
        String reason,
        BigDecimal amount,
        String detail
) {
}

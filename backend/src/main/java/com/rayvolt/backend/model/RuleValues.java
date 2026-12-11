package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.util.stream.Stream;

@Embeddable
public record RuleValues(Integer minimumBattery, Integer graceMinutes, BigDecimal overtimeRate,
        BigDecimal noHubFee, BigDecimal damageFee, BigDecimal speedingFee, BigDecimal depositAmount) {
    public RuleValues {
        if (minimumBattery == null || minimumBattery < 0 || minimumBattery > 100
                || graceMinutes == null || graceMinutes < 0) {
            throw new BadRequestException("Battery must be between 0 and 100%; grace minutes must be non-negative");
        }
        if (Stream.of(overtimeRate, noHubFee, damageFee, speedingFee, depositAmount)
                .anyMatch(value -> value == null || value.signum() < 0
                        || value.stripTrailingZeros().scale() > 2
                        || value.compareTo(new BigDecimal("10000000000")) >= 0)) {
            throw new BadRequestException("Amounts must be non-negative EUR values with at most two decimal places and below 10 billion");
        }
    }
}

package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import com.rayvolt.backend.errors.BadRequestException;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.util.stream.Stream;

@Embeddable
@Schema(description = "Global trip rules: minimum battery 0 to 100 %, grace minutes and non-negative EUR amounts with at most two decimals", example = """
        {"minimumBattery": 20, "graceMinutes": 5, "overtimeRate": 0.25, "noHubFee": 5.00, "damageFee": 50.00, "speedingFee": 10.00, "depositAmount": 20.00}""")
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

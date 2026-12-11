package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-52")
class RuleValuesTest {
    @ParameterizedTest @ValueSource(ints = {0, 1, 99, 100})
    void acceptsInclusiveBatteryLimitsAndZeroAmounts(int battery) {
        assertThat(values(battery, 0, BigDecimal.ZERO).minimumBattery()).as("Inclusive battery limits").isEqualTo(battery);
    }

    @ParameterizedTest @ValueSource(ints = {-1, 101})
    void rejectsBatteryOutsideLimits(int battery) {
        assertThatThrownBy(() -> values(battery, 5, BigDecimal.ZERO)).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest @ValueSource(strings = {"-0.01", "0.001", "10000000000"})
    void rejectsInvalidAmountsInEveryField(String amount) {
        BigDecimal bad = new BigDecimal(amount);
        for (int field = 0; field < 5; field++) {
            BigDecimal[] fees = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
            fees[field] = bad;
            assertThatThrownBy(() -> new RuleValues(10, 5, fees[0], fees[1], fees[2], fees[3], fees[4]))
                    .as("Every amount must be non-negative and representable in EUR cents").isInstanceOf(BadRequestException.class);
        }
    }

    @Test void requiresBatteryGraceAndAllAmounts() {
        assertThatThrownBy(() -> values(null, 5, BigDecimal.ZERO)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> values(10, null, BigDecimal.ZERO)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> values(10, -1, BigDecimal.ZERO)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> values(10, 5, null)).isInstanceOf(BadRequestException.class);
        assertThat(values(100, Integer.MAX_VALUE, new BigDecimal("9999999999.99")).graceMinutes())
                .as("Grace minutes must not overflow during trip calculations").isEqualTo(Integer.MAX_VALUE);
    }

    private RuleValues values(Integer battery, Integer grace, BigDecimal amount) {
        return new RuleValues(battery, grace, amount, amount, amount, amount, amount);
    }
}

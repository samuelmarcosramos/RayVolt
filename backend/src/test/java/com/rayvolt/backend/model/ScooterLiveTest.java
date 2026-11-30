package com.rayvolt.backend.model;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("PT-36")
class ScooterLiveTest {
    private final Scooter scooter = new Scooter(7L, "Standard", 1L, ScooterStatus.AVAILABLE);

    private ScooterState stateWithBattery(int battery) {
        return new ScooterState(new TelemetryReading(7L, Instant.parse("2026-11-28T10:00:00Z"), battery, true, 0,
                1L, 40.612, -8.7175, PositionStatus.AT_HUB, false), Instant.parse("2026-11-28T10:00:01Z"));
    }

    @ParameterizedTest
    @CsvSource({"0, true", "9, true", "10, false", "11, false", "100, false"})
    void batteryBelowTheBookingMinimumIsLow(int battery, boolean low) {
        assertThat(ScooterLive.of(scooter, stateWithBattery(battery), "Main Gate").lowBattery()).isEqualTo(low);
    }

    @Test
    void scooterWithoutTelemetryIsNotLow() {
        assertThat(ScooterLive.of(scooter, null, null).lowBattery()).isFalse();
    }
}

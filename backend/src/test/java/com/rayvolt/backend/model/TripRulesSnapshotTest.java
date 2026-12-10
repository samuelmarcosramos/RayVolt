package com.rayvolt.backend.model;

import com.rayvolt.backend.RulesFixture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-52")
class TripRulesSnapshotTest {
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    @ParameterizedTest @CsvSource({"2399,0", "2400,0", "2401,1", "2460,1", "2461,2"})
    void roundsOvertimeOnlyAfterConfiguredGrace(long seconds, long minutes) {
        var rules = configured();
        var trip = trip(rules);
        trip.end(NOW.plusSeconds(seconds), state(), null);
        assertThat(trip.getOvertimeMinutes()).as("Overtime begins strictly after the configured ten-minute grace").isEqualTo(minutes);
        assertThat(trip.getOvertimeCharge()).isEqualByComparingTo(new BigDecimal("1.25").multiply(BigDecimal.valueOf(minutes)));
        assertThat(trip.getNoHubCharge()).isEqualByComparingTo("8.00");
    }

    @Test @Tag("PT-55")
    void damageUsesTheStoredFeeAndIsIncludedInTotalCharges() {
        var trip = trip(configured());
        var damaged = new ScooterState(new TelemetryReading(7L, NOW, 80, true, 0, 1L, 40, -8,
                PositionStatus.AT_HUB, true), NOW);
        trip.end(NOW.plusSeconds(60), damaged, 1L);
        assertThat(trip.getDamageCharge()).isEqualByComparingTo("15");
        assertThat(trip.getTotalCharge()).isEqualByComparingTo("15");
        assertThatThrownBy(() -> trip(RulesFixture.defaults()).settleDeposit(null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test void oldTripsKeepTheirRulesWhileNewTripsUseChangedRules() {
        var old = trip(RulesFixture.defaults());
        var recent = trip(configured());
        old.end(NOW.plusSeconds(2401), state(), null);
        recent.end(NOW.plusSeconds(2401), state(), null);
        assertThat(old.getOvertimeCharge()).as("Existing trip retains the old grace and overtime rate").isEqualByComparingTo("3.00");
        assertThat(old.getNoHubCharge()).isEqualByComparingTo("5.00");
        assertThat(recent.getOvertimeCharge()).isEqualByComparingTo("1.25");
        assertThat(recent.getRules().getValues().damageFee()).isEqualByComparingTo("15.00");
        assertThat(recent.getRules().getValues().speedingFee()).isEqualByComparingTo("3.00");
        assertThat(recent.getRules().getValues().depositAmount()).isEqualByComparingTo("25.00");
        assertThat(recent.getRules().getValues().minimumBattery()).isEqualTo(30);
    }

    private Trip trip(TripRules rules) { return new Trip(1L, 7L, NOW, 1L, 0, 30, rules); }
    private TripRules configured() {
        return new TripRules(new RuleValues(30, 10, new BigDecimal("1.25"), new BigDecimal("8.00"),
                new BigDecimal("15.00"), new BigDecimal("3.00"), new BigDecimal("25.00")), "manager-2", NOW);
    }
    private ScooterState state() {
        return new ScooterState(new TelemetryReading(7L, NOW, 80, true, 0, null, 40, -8, PositionStatus.OUTSIDE_HUB, false), NOW);
    }
}

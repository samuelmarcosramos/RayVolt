package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.ConflictException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("PT-69")
class TripSpeedingChargeTest {
    private static final Instant START = Instant.parse("2026-12-12T10:00:00Z");
    private static final SpeedZone YARD = new SpeedZone(2L, "Production yard", 40.6043, -8.7202, 120, 10);
    private static final SpeedZone DOCKS = new SpeedZone(3L, "Loading docks", 40.6020, -8.7135, 110, 15);

    private static Trip trip(String speedingFee) {
        TripRules rules = new TripRules(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                BigDecimal.ZERO, new BigDecimal(speedingFee), new BigDecimal("20.00")), "ana", START);
        return new Trip(3L, 7L, START, 1L, 0, 30, rules);
    }

    private static void endAtHub(Trip trip) {
        trip.end(START.plusSeconds(600), new ScooterState(new TelemetryReading(7L, START.plusSeconds(590), 80, true,
                0, 1L, 40.6108, -8.7175, PositionStatus.AT_HUB, false), START.plusSeconds(590)), 1L);
    }

    @Test
    void aSpeedAboveTheZoneLimitIsChargedTheSpeedingFeeWithZoneAndSpeed() {
        Trip trip = trip("2.00");
        assertThat(trip.chargeSpeeding(YARD, 18.4, START.plusSeconds(60))).as("Charged").isTrue();
        assertThat(trip.getSpeedingCharges()).singleElement().satisfies(charge -> {
            assertThat(charge.getZoneName()).isEqualTo("Production yard");
            assertThat(charge.getSpeedKmh()).isEqualTo(18.4);
            assertThat(charge.getLimitKmh()).isEqualTo(10);
            assertThat(charge.getAmount()).isEqualByComparingTo("2.00");
            assertThat(charge.getRecordedAt()).isEqualTo(START.plusSeconds(60));
        });
    }

    @Test
    void aSpeedAtOrUnderTheLimitIsNotCharged() {
        Trip trip = trip("2.00");
        assertThat(trip.chargeSpeeding(YARD, 10, START)).as("At the limit").isFalse();
        assertThat(trip.chargeSpeeding(YARD, 6, START)).as("Under the limit").isFalse();
        assertThat(trip.getSpeedingCharges()).isEmpty();
    }

    @Test
    void theSameZoneIsChargedAtMostOncePerTrip() {
        Trip trip = trip("2.00");
        trip.chargeSpeeding(YARD, 12, START.plusSeconds(10));
        assertThat(trip.chargeSpeeding(YARD, 20, START.plusSeconds(20))).as("Second time in the same zone").isFalse();
        assertThat(trip.getSpeedingCharges()).hasSize(1);
        assertThat(trip.getSpeedingCharge()).isEqualByComparingTo("2.00");
    }

    @Test
    void eachZoneIsChargedOnce() {
        Trip trip = trip("2.00");
        trip.chargeSpeeding(YARD, 12, START.plusSeconds(10));
        assertThat(trip.chargeSpeeding(DOCKS, 16, START.plusSeconds(20))).as("Another zone").isTrue();
        assertThat(trip.getSpeedingCharges()).extracting(SpeedingCharge::getZoneName)
                .containsExactly("Production yard", "Loading docks");
        assertThat(trip.getSpeedingCharge()).isEqualByComparingTo("4.00");
    }

    @Test
    void theFeeComesFromTheRulesTheTripStartedWith() {
        Trip trip = trip("3.50");
        trip.chargeSpeeding(YARD, 12, START);
        assertThat(trip.getSpeedingCharge()).isEqualByComparingTo("3.50");
    }

    @Test
    void tripsWithoutRulesAreChargedTwoEuros() {
        Trip trip = new Trip(3L, 7L, START, 1L, 0, 30, new BigDecimal("0.50"));
        trip.chargeSpeeding(YARD, 12, START);
        assertThat(trip.getSpeedingCharge()).isEqualByComparingTo("2.00");
    }

    @Test
    void theSpeedingFeeIsPartOfTheTotalCharge() {
        Trip trip = trip("2.00");
        trip.chargeSpeeding(YARD, 12, START);
        endAtHub(trip);
        assertThat(trip.getTotalCharge()).as("Total with no other fees").isEqualByComparingTo("2.00");
    }

    @Test
    void anEndedTripIsNotCharged() {
        Trip trip = trip("2.00");
        endAtHub(trip);
        assertThatThrownBy(() -> trip.chargeSpeeding(YARD, 12, START)).isInstanceOf(ConflictException.class);
        assertThat(trip.getSpeedingCharges()).isEmpty();
    }
}

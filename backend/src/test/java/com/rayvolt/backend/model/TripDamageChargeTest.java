package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("PT-59")
class TripDamageChargeTest {
    private static final Instant START = Instant.parse("2026-12-10T10:00:00Z");

    private static TripRules rules(String damageFee) {
        return new TripRules(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                new BigDecimal(damageFee), new BigDecimal("2.00"), new BigDecimal("20.00")), "ana", START);
    }

    private static Trip endedTrip(String damageFee) {
        Trip trip = new Trip(3L, 7L, START, 1L, 0, 30, rules(damageFee));
        trip.end(START.plusSeconds(600), new ScooterState(new TelemetryReading(7L, START.plusSeconds(590), 80, true,
                0, 1L, 40.6108, -8.7175, PositionStatus.AT_HUB, false), START.plusSeconds(590)), 1L);
        return trip;
    }

    @Test
    void feeUpToTheTripsDamageFeeIsCharged() {
        Trip trip = endedTrip("40.00");
        trip.chargeDamage(new BigDecimal("25.5"));
        assertThat(trip.getDamageCharge()).isEqualByComparingTo("25.50");
    }

    @Test
    void feeEqualToTheDamageFeeIsCharged() {
        Trip trip = endedTrip("40.00");
        trip.chargeDamage(new BigDecimal("40.00"));
        assertThat(trip.getDamageCharge()).isEqualByComparingTo("40.00");
    }

    @Test
    void feeOneCentAboveTheDamageFeeIsRefused() {
        Trip trip = endedTrip("40.00");
        assertThatThrownBy(() -> trip.chargeDamage(new BigDecimal("40.01")))
                .isInstanceOf(BadRequestException.class).hasMessage("Damage fee must be at most 40.00 EUR");
        assertThat(trip.getDamageCharge()).isNull();
    }

    @Test
    void zeroOrNegativeFeeIsRefused() {
        Trip trip = endedTrip("40.00");
        assertThatThrownBy(() -> trip.chargeDamage(BigDecimal.ZERO)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> trip.chargeDamage(new BigDecimal("-1"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> trip.chargeDamage(null)).isInstanceOf(BadRequestException.class);
        assertThat(trip.getDamageCharge()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.001", "0.004", "0.005", "25.501"})
    void feeWithFractionsOfACentIsRefused(String fee) {
        Trip trip = endedTrip("40.00");
        assertThatThrownBy(() -> trip.chargeDamage(new BigDecimal(fee)))
                .isInstanceOf(BadRequestException.class).hasMessage("Damage fee can have at most 2 decimal places");
        assertThat(trip.getDamageCharge()).isNull();
    }

    @Test
    void oneCentIsTheSmallestFee() {
        Trip trip = endedTrip("40.00");
        trip.chargeDamage(new BigDecimal("0.01"));
        assertThat(trip.getDamageCharge()).isEqualByComparingTo("0.01");
    }

    @Test
    void trailingZerosAreNotFractionsOfACent() {
        Trip trip = endedTrip("40.00");
        trip.chargeDamage(new BigDecimal("25.500"));
        assertThat(trip.getDamageCharge()).isEqualByComparingTo("25.50");
    }

    @Test
    void confirmedDamageIsAddedToTheTotalCharge() {
        Trip trip = endedTrip("40.00");
        BigDecimal before = trip.getTotalCharge();
        trip.chargeDamage(new BigDecimal("25.00"));
        assertThat(trip.getTotalCharge()).isEqualByComparingTo(before.add(new BigDecimal("25.00")));
    }

    @Test
    void noFeeCanBeChargedWhileTheClientManagerDamageFeeIsZero() {
        Trip trip = endedTrip("0.00");
        assertThatThrownBy(() -> trip.chargeDamage(new BigDecimal("0.01"))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void aTripIsChargedForDamageOnlyOnce() {
        Trip trip = endedTrip("40.00");
        trip.chargeDamage(new BigDecimal("10.00"));
        assertThatThrownBy(() -> trip.chargeDamage(new BigDecimal("10.00"))).isInstanceOf(ConflictException.class);
        assertThat(trip.getDamageCharge()).isEqualByComparingTo("10.00");
    }

    @Test
    void anActiveTripCannotBeChargedForDamage() {
        Trip trip = new Trip(3L, 7L, START, 1L, 0, 30, rules("40.00"));
        assertThatThrownBy(() -> trip.chargeDamage(new BigDecimal("10.00"))).isInstanceOf(ConflictException.class);
    }

    @Test
    void theTripsOwnRulesSetTheLimitAndATripWithoutRulesHasNoLimit() {
        assertThat(endedTrip("15.00").maxDamageFee()).isEqualByComparingTo("15.00");
        Trip legacy = new Trip(3L, 7L, START, 1L, 0, 30, new BigDecimal("0.50"));
        assertThat(legacy.maxDamageFee()).isEqualByComparingTo("0");
    }
}

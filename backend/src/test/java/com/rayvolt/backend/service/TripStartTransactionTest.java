package com.rayvolt.backend.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.*;
import com.rayvolt.backend.errors.*;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-16")
class TripStartTransactionTest {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final TripRepository trips = mock(TripRepository.class);
    private final TripRiderRepository riders = mock(TripRiderRepository.class);
    private final TripPolicyRepository policies = mock(TripPolicyRepository.class);
    private final TripBookingRepository bookings = mock(TripBookingRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final ScooterLifecycleService lifecycle = mock(ScooterLifecycleService.class);
    private final PaymentGateway deposits = mock(PaymentGateway.class);
    private final SseService sse = mock(SseService.class);
    private final TripRulesService rules = mock(TripRulesService.class);
    private final Instant now = Instant.parse("2026-11-25T10:00:00Z");
    private final TripStartTransaction service = new TripStartTransaction(trips, riders, policies, bookings, scooters,
            states, lifecycle, deposits, sse, Clock.fixed(now, ZoneOffset.UTC), rules, new BusinessEvents(meters));
    private Scooter scooter;

    @BeforeEach
    void setup() {
        when(rules.current()).thenReturn(com.rayvolt.backend.RulesFixture.defaults());
        rider(RiderCategory.WORKER);
        scooter = new Scooter(7L, "Standard", 1L, ScooterStatus.AVAILABLE);
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter));
        when(bookings.findByRiderIdAndExpiresAtAfter(1L, now)).thenReturn(List.of());
        when(trips.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        telemetry(PositionStatus.AT_HUB, true, false);
    }

    private void rider(RiderCategory category) {
        when(riders.findByIdForUpdate(1L)).thenReturn(Optional.of(new TripRider(1L, category, true,
                category.requiresDeposit() ? LocalDate.of(2026, 12, 1) : null)));
        when(policies.findById(category)).thenReturn(Optional.of(new TripPolicy(category, LocalTime.MIN,
                LocalTime.MIN, "Europe/Lisbon", 30, Set.of("Standard"))));
    }

    private void telemetry(PositionStatus position, boolean locked, boolean fault) {
        when(states.findById(7L)).thenReturn(Optional.of(new ScooterState(new TelemetryReading(
                7L, now, 10, locked, 0, 1L, 40, -8, position, fault), now)));
    }

    @Test
    void confirmedUnlockIsCountedAsAStartedTrip() {
        Trip trip = mock(Trip.class);
        when(trips.findByIdForUpdate(5L)).thenReturn(Optional.of(trip));
        service.confirm(5L);
        verify(trip).confirmUnlock();
        assertThat(counted("trip_started")).isEqualTo(1);
    }

    @Test
    void startsAvailableScooterAtHubAndCapturesPolicy() {
        Trip trip = service.prepare(1L, 7L);
        assertThat(trip.getRiderId()).isEqualTo(1L);
        assertThat(trip.getStartedAt()).isEqualTo(now);
        assertThat(trip.getStartHubId()).isEqualTo(1L);
        verify(lifecycle).changeStatus(7L, ScooterStatus.IN_USE, StateChangeCause.USER);
        verifyNoInteractions(deposits);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"29,false", "30,true", "31,true"})
    @Tag("PT-52")
    void configuredBatteryThresholdAppliesAtStart(int battery, boolean allowed) {
        var snapshot = new TripRules(new RuleValues(30, 8, BigDecimal.ONE, BigDecimal.TEN,
                BigDecimal.ONE, BigDecimal.ONE, new BigDecimal("25.00")), "manager-2", now);
        when(rules.current()).thenReturn(snapshot);
        when(states.findById(7L)).thenReturn(Optional.of(new ScooterState(new TelemetryReading(
                7L, now, battery, true, 0, 1L, 40, -8, PositionStatus.AT_HUB, false), now)));
        if (allowed) {
            assertThat(service.prepare(1L, 7L).getRules()).as("Trip retains the exact rule revision used at start").isSameAs(snapshot);
        } else {
            assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class).hasMessageContaining("30%");
            verify(trips, never()).save(any());
        }
    }

    @Test @Tag("PT-52")
    void zeroDepositDoesNotHoldFundsForVisitors() {
        rider(RiderCategory.VISITOR);
        var values = com.rayvolt.backend.RulesFixture.defaults().getValues();
        when(rules.current()).thenReturn(new TripRules(new RuleValues(10, 5, values.overtimeRate(), values.noHubFee(),
                values.damageFee(), values.speedingFee(), BigDecimal.ZERO), "manager", now));
        assertThat(service.prepare(1L, 7L).getRules().getValues().depositAmount()).isEqualByComparingTo("0");
        verifyNoInteractions(deposits);
    }

    @Test @Tag("PT-52")
    void configuredDepositIsPassedFromTheSameSnapshot() {
        rider(RiderCategory.VISITOR);
        var values = com.rayvolt.backend.RulesFixture.defaults().getValues();
        when(rules.current()).thenReturn(new TripRules(new RuleValues(10, 5, values.overtimeRate(), values.noHubFee(),
                values.damageFee(), values.speedingFee(), new BigDecimal("35.00")), "manager", now));
        service.prepare(1L, 7L);
        verify(deposits).hold(1L, new BigDecimal("35.00"));
        verify(rules).current();
    }

    @Test
    void consumesTheRidersUnexpiredReservation() {
        scooter.changeStatus(ScooterStatus.RESERVED);
        TripBooking booking = new TripBooking(7L, 1L, now.plusSeconds(1));
        when(bookings.findById(7L)).thenReturn(Optional.of(booking));
        service.prepare(1L, 7L);
        verify(bookings).delete(booking);
    }

    @Test
    void anotherRidersReservationCannotBeStarted() {
        scooter.changeStatus(ScooterStatus.RESERVED);
        when(bookings.findById(7L)).thenReturn(Optional.of(new TripBooking(7L, 2L, now.plusSeconds(600))));
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(deposits, lifecycle);
    }

    @Test
    void failedDepositDoesNotSaveTripOrUnlock() {
        rider(RiderCategory.CONTRACTOR);
        when(deposits.hold(1L, new BigDecimal("20.00"))).thenThrow(new ConflictException("Deposit hold failed"));
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        verify(trips, never()).save(any());
        verifyNoInteractions(lifecycle);
    }

    @Test
    void visitorDepositIsHeldBeforeTripPersistenceAndStateChange() {
        rider(RiderCategory.VISITOR);
        service.prepare(1L, 7L);
        var order = inOrder(deposits, trips, lifecycle);
        order.verify(deposits).hold(1L, new BigDecimal("20.00"));
        order.verify(trips).save(any());
        order.verify(lifecycle).changeStatus(7L, ScooterStatus.IN_USE, StateChangeCause.USER);
    }

    @Test
    void existingTripOrOtherBookingBlocksStart() {
        when(trips.existsByRiderIdAndEndedAtIsNull(1L)).thenReturn(true);
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        when(trips.existsByRiderIdAndEndedAtIsNull(1L)).thenReturn(false);
        when(bookings.findByRiderIdAndExpiresAtAfter(1L, now))
                .thenReturn(List.of(new TripBooking(8L, 1L, now.plusSeconds(600))));
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(deposits);
    }

    @Test
    void missingFaultyUnlockedOrOutsideTelemetryBlocksStart() {
        when(states.findById(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        telemetry(PositionStatus.AT_HUB, false, false);
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        telemetry(PositionStatus.AT_HUB, true, true);
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        telemetry(PositionStatus.OUTSIDE_HUB, true, false);
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(deposits);
    }

    @Test
    void unknownScooterAndMissingPolicyAreRejected() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(NotFoundException.class);
        when(policies.findById(RiderCategory.WORKER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.prepare(1L, 7L)).isInstanceOf(ForbiddenException.class);
    }

    private double counted(String event) {
        return meters.get("rayvolt.business.events").tag("event", event).counter().count();
    }
}

package com.rayvolt.backend.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-55")
class TripDepositSettlementTest {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    private final TripRepository trips = mock(TripRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final ScooterLifecycleService lifecycle = mock(ScooterLifecycleService.class);
    private final SseService sse = mock(SseService.class);
    private final MaintenanceTicketService tickets = mock(MaintenanceTicketService.class);
    private final PaymentGateway deposits = mock(PaymentGateway.class);
    private final ClientPricingService pricing = mock(ClientPricingService.class);
    private final TripService service = new TripService(trips, scooters, states, hubs, lifecycle,
            sse, tickets, Clock.fixed(NOW, ZoneOffset.UTC), deposits, pricing, new BusinessEvents(meters));
    private Trip trip;

    @BeforeEach void activeTrip() {
        when(pricing.lockedRate()).thenReturn(new BigDecimal("0.10"));
        var rules = new TripRules(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5"),
                new BigDecimal("7.50"), new BigDecimal("2"), new BigDecimal("20")), "manager", NOW);
        trip = new Trip(1L, 7L, NOW.minusSeconds(600), 1L, 0, 30, rules);
        when(trips.findScooterIdById(3L)).thenReturn(Optional.of(7L));
        when(trips.findByIdForUpdate(3L)).thenReturn(Optional.of(trip));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(new Scooter(7L, "Standard", 1L, ScooterStatus.IN_USE)));
        when(trips.save(trip)).thenReturn(trip);
        when(hubs.existsById(1L)).thenReturn(true);
        telemetry(false);
    }

    private void telemetry(boolean fault) {
        when(states.findById(7L)).thenReturn(Optional.of(new ScooterState(new TelemetryReading(
                7L, NOW, 80, true, 0, 1L, 40, -8, PositionStatus.AT_HUB, fault), NOW)));
    }

    @Test void settlementIsSavedWithTheTripOutcome() {
        var settlement = new DepositSettlement(new BigDecimal("20"), BigDecimal.ZERO, new BigDecimal("20"));
        when(deposits.settle(3L, new BigDecimal("0.00"))).thenReturn(settlement);
        service.end(3L);
        assertThat(trip.getDepositSettlement()).isEqualTo(settlement);
        var order = inOrder(deposits, lifecycle, trips);
        order.verify(deposits).settle(3L, new BigDecimal("0.00"));
        order.verify(lifecycle).changeStatus(any(), any(), any());
        order.verify(trips).save(trip);
    }

    @Test void settlementFailureDoesNotSaveOrPublishAnEnd() {
        when(deposits.settle(any(), any())).thenThrow(new ConflictException("Sandbox account not found"));
        assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class);
        verify(trips, never()).save(any());
        verifyNoInteractions(lifecycle, sse);
    }

    @Test void aTelemetryFaultDoesNotChargeTheConfiguredDamageFee() {
        telemetry(true);
        service.end(3L);
        assertThat(trip.getTotalCharge()).as("A scooter fault is not rider-caused damage").isEqualByComparingTo("0.00");
        verify(deposits).settle(3L, new BigDecimal("0.00"));
        verify(lifecycle).changeStatus(7L, ScooterStatus.MAINTENANCE, StateChangeCause.TELEMETRY);
    }

    @Test void aDamageReportDefersSettlementUntilTheTechnicianDecides() {
        when(trips.findRiderIdById(3L)).thenReturn(Optional.of(1L));
        service.endForRider(3L, 1L, new DamageReport("Synthetic brake damage"));
        assertThat(trip.getDepositSettlement()).isNull();
        verifyNoInteractions(deposits);
        verify(tickets).createFromDamageReport(3L, 7L, "Synthetic brake damage");
    }
}

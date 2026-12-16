package com.rayvolt.backend.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.rayvolt.backend.errors.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import org.mockito.InOrder;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-37")
class TripServiceReportDamageTest {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final TripRepository trips = mock(TripRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final ScooterLifecycleService lifecycle = mock(ScooterLifecycleService.class);
    private final SseService sse = mock(SseService.class);
    private final MaintenanceTicketService tickets = mock(MaintenanceTicketService.class);
    private final Instant now = Instant.parse("2026-11-25T10:00:00Z");
    private final ClientPricingService pricing = mock(ClientPricingService.class);
    private final TripService service = new TripService(trips, scooters, states, hubs, lifecycle,
            sse, tickets, Clock.fixed(now, ZoneOffset.UTC), mock(PaymentGateway.class), pricing, new BusinessEvents(meters));
    private final DamageReport damage = new DamageReport("Front brake does not work");
    private Trip trip;

    @BeforeEach
    void setup() {
        when(pricing.lockedRate()).thenReturn(new BigDecimal("0.10"));
        trip = new Trip(1L, 7L, now.minusSeconds(600), 1L, 0, 30, BigDecimal.ONE);
        when(trips.findRiderIdById(3L)).thenReturn(Optional.of(1L));
        when(trips.findScooterIdById(3L)).thenReturn(Optional.of(7L));
        when(trips.findByIdForUpdate(3L)).thenReturn(Optional.of(trip));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(new Scooter(7L, "Standard", 1L, ScooterStatus.IN_USE)));
        when(trips.save(trip)).thenReturn(trip);
        when(hubs.existsById(2L)).thenReturn(true);
    }

    private void telemetry(PositionStatus position) {
        when(states.findById(7L)).thenReturn(Optional.of(new ScooterState(new TelemetryReading(7L, now, 80, false,
                0, position == PositionStatus.AT_HUB ? 2L : null, 40, -8, position, false), now)));
    }

    @Test
    void damageReportOpensATicketForTheTripAndItsScooterWithTheDescription() {
        telemetry(PositionStatus.AT_HUB);
        assertThat(service.endForRider(3L, 1L, damage)).isSameAs(trip);
        verify(tickets).createFromDamageReport(3L, 7L, "Front brake does not work");
        assertThat(trip.getEndedAt()).isEqualTo(now);
    }

    @Test
    void ticketIsOpenedBeforeTheTripEnds() {
        telemetry(PositionStatus.AT_HUB);
        service.endForRider(3L, 1L, damage);
        InOrder order = inOrder(tickets, trips, lifecycle);
        order.verify(tickets).createFromDamageReport(3L, 7L, "Front brake does not work");
        order.verify(trips).save(trip);
    }

    @Test
    void damageReportAddsNoCharge() {
        telemetry(PositionStatus.AT_HUB);
        Trip ended = service.endForRider(3L, 1L, damage);
        assertThat(ended.getOvertimeCharge()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(ended.getNoHubCharge()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void endWithoutDamageOpensNoTicket() {
        telemetry(PositionStatus.AT_HUB);
        service.endForRider(3L, 1L);
        verifyNoInteractions(tickets);
    }

    @Test
    void anotherRiderCannotReportDamageOnTheTrip() {
        when(trips.findRiderIdById(3L)).thenReturn(Optional.of(2L));
        assertThatThrownBy(() -> service.endForRider(3L, 1L, damage)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(tickets, lifecycle);
        assertThat(trip.getEndedAt()).isNull();
    }

    @Test
    void unknownTripOpensNoTicket() {
        when(trips.findRiderIdById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.endForRider(99L, 1L, damage)).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(tickets);
    }

    @Test
    void failedEndAfterTheTicketPropagatesSoTheTransactionRollsBack() {
        telemetry(PositionStatus.MOVING);
        assertThatThrownBy(() -> service.endForRider(3L, 1L, damage)).isInstanceOf(ConflictException.class);
        assertThat(trip.getEndedAt()).isNull();
        verify(trips, never()).save(any());
    }
}

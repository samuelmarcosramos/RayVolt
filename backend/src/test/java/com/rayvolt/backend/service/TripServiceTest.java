package com.rayvolt.backend.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.rayvolt.backend.errors.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-17")
class TripServiceTest {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final TripRepository trips = mock(TripRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final ScooterLifecycleService lifecycle = mock(ScooterLifecycleService.class);
    private final SseService sse = mock(SseService.class);
    private final Instant now = Instant.parse("2026-11-25T10:00:00Z");
    private final ClientPricingService pricing = mock(ClientPricingService.class);
    private final TripService service = new TripService(trips, scooters, states, hubs, lifecycle,
            sse, mock(MaintenanceTicketService.class), Clock.fixed(now, ZoneOffset.UTC), mock(PaymentGateway.class), pricing, new BusinessEvents(meters));
    private Trip trip;
    private Scooter scooter;

    @BeforeEach
    void setup() {
        when(pricing.lockedRate()).thenReturn(new BigDecimal("0.10"));
        trip = new Trip(7L, now.minusSeconds(600), 1L, 0, 30, BigDecimal.ONE);
        scooter = new Scooter(7L, "Standard", 1L, ScooterStatus.IN_USE);
        when(trips.findScooterIdById(3L)).thenReturn(Optional.of(7L));
        when(trips.findByIdForUpdate(3L)).thenReturn(Optional.of(trip));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter));
        when(trips.save(trip)).thenReturn(trip);
        when(hubs.existsById(2L)).thenReturn(true);
    }

    private ScooterState telemetry(Long hub, PositionStatus position, boolean fault) {
        ScooterState state = new ScooterState(new TelemetryReading(7L, now, 80, false,
                0, hub, 40, -8, position, fault), now);
        when(states.findById(7L)).thenReturn(Optional.of(state));
        return state;
    }

    @Test
    void returnsToAnotherHub() {
        ScooterState state = telemetry(2L, PositionStatus.AT_HUB, false);
        assertThat(service.end(3L)).isSameAs(trip);
        assertThat(trip.getEndHubId()).isEqualTo(2L);
        assertThat(trip.getNoHubCharge()).as("Ending inside a hub has no outside-hub charge").isEqualByComparingTo("0.00");
        assertThat(scooter.getHubId()).as("Telemetry owns fleet hub updates").isEqualTo(1L);
        verify(scooters, never()).save(any());
        verify(lifecycle).changeStatus(7L, ScooterStatus.AVAILABLE, StateChangeCause.USER);
        verify(sse).publish(scooter, state);
        assertThat(counted("trip_ended")).isEqualTo(1);
    }

    @Test
    void telemetryFaultRequiresMaintenanceWithTelemetryCause() {
        telemetry(2L, PositionStatus.AT_HUB, true);
        service.end(3L);
        verify(lifecycle).changeStatus(7L, ScooterStatus.MAINTENANCE, StateChangeCause.TELEMETRY);
    }

    @Test
    void endsOutsideHubEvenWhenTelemetryStillContainsLastHub() {
        telemetry(1L, PositionStatus.OUTSIDE_HUB, false);
        assertThat(service.end(3L).getNoHubCharge()).isEqualByComparingTo("5.00");
        assertThat(trip.getEndHubId()).isNull();
    }

    @Test
    void movingTelemetryCannotEndOrChargeTheTrip() {
        for (Long hubId : new Long[] {1L, null}) {
            telemetry(hubId, PositionStatus.MOVING, false);
            assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class)
                    .hasMessage("Wait for stationary telemetry before ending the trip");
            assertThat(trip.getEndedAt()).isNull();
            assertThat(trip.getNoHubCharge()).isNull();
            assertThat(trip.getOvertimeCharge()).isNull();
        }
        verify(trips, never()).save(any());
        verifyNoInteractions(lifecycle, sse);
    }

    @Test
    void missingTelemetryDoesNotEndTrip() {
        assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class);
        assertThat(trip.getEndedAt()).isNull();
        verifyNoInteractions(lifecycle, sse);
    }

    @Test
    void missingTripReturnsNotFound() {
        assertThatThrownBy(() -> service.end(99L)).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(scooters);
    }

    @Test
    void duplicateEndCannotChargeAgain() {
        telemetry(2L, PositionStatus.AT_HUB, false);
        service.end(3L);
        assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class);
        verify(trips, times(1)).save(trip);
        assertThat(counted("trip_ended")).isEqualTo(1);
    }


    @Test
    void nonRidingScooterCannotEndAnActiveTrip() {
        scooter.changeStatus(ScooterStatus.AVAILABLE);
        assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(lifecycle);
    }

    @Test
    void hubPositionRequiresAHubId() {
        telemetry(null, PositionStatus.AT_HUB, false);
        assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class);
        assertThat(trip.getEndedAt()).isNull();
        verify(trips, never()).save(any());
    }

    @Test
    void unknownHubAndPreTripTelemetryAreRejected() {
        telemetry(99L, PositionStatus.AT_HUB, false);
        assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class);
        when(states.findById(7L)).thenReturn(Optional.of(new ScooterState(new TelemetryReading(
                7L, now.minusSeconds(601), 80, false, 0, 2L, 40, -8, PositionStatus.AT_HUB, false), now)));
        assertThatThrownBy(() -> service.end(3L)).isInstanceOf(ConflictException.class);
        verify(trips, never()).save(any());
    }

    @Test
    void anotherRiderCannotEndTheTrip() {
        when(trips.findRiderIdById(3L)).thenReturn(Optional.of(2L));
        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(lifecycle, sse);
    }

    private double counted(String event) {
        return meters.get("rayvolt.business.events").tag("event", event).counter().count();
    }
}

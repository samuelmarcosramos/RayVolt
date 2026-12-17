package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-16")
class TripReadServiceTest {
    private final TripRepository trips = mock(TripRepository.class);
    private final TripRiderRepository riders = mock(TripRiderRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final MaintenanceTicketRepository tickets = mock(MaintenanceTicketRepository.class);
    private final TripReadService service = new TripReadService(trips, riders, states, hubs, tickets);
    private final Instant now = Instant.parse("2026-11-25T10:00:00Z");

    @Test
    void currentUnlockedTelemetryCanConfirmAnUncertainAttempt() {
        Trip trip = new Trip(1L, 7L, now, 2L, 0, 30, BigDecimal.ONE);
        when(riders.findByIdForUpdate(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        when(trips.findByRiderIdAndEndedAtIsNullAndCancelledAtIsNull(1L)).thenReturn(Optional.of(trip));
        when(states.findById(7L)).thenReturn(Optional.of(new ScooterState(new TelemetryReading(7L, now,
                80, false, 0, 2L, 40, -8, PositionStatus.AT_HUB, false), now)));
        assertThat(service.current(1L)).contains(trip);
        assertThat(trip.isUnlockConfirmed()).isTrue();
        verify(trips).save(trip);
    }

    @Test
    void anotherRiderCannotReadTheTrip() {
        when(trips.findById(3L)).thenReturn(Optional.of(new Trip(1L, 7L, now, 2L, 0, 30, BigDecimal.ONE)));
        assertThatThrownBy(() -> service.get(3L, 2L)).isInstanceOf(ForbiddenException.class);
        assertThat(service.get(3L, 1L).getRiderId()).isEqualTo(1L);
        assertThatThrownBy(() -> service.current(99L)).isInstanceOf(ForbiddenException.class);
    }

}

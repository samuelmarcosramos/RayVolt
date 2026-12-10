package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import org.mockito.InOrder;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-17")
class TripEndServiceTest {
    private final TripRepository trips = mock(TripRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final CommandService commands = mock(CommandService.class);
    private final TripService tripService = mock(TripService.class);
    private final Instant now = Instant.parse("2026-11-25T10:00:00Z");
    private final TripEndService service = new TripEndService(trips, states, commands, tripService,
            Duration.ofMillis(300));
    private Trip trip;

    @BeforeEach
    void setup() {
        trip = new Trip(1L, 7L, now.minusSeconds(600), 1L, 0, 30, BigDecimal.ONE);
        trip.confirmUnlock();
        when(trips.findById(3L)).thenReturn(Optional.of(trip));
        when(tripService.endForRider(3L, 1L)).thenReturn(trip);
    }

    private ScooterState state(PositionStatus position) {
        return state(position, position != PositionStatus.MOVING);
    }

    private ScooterState state(PositionStatus position, boolean locked) {
        return new ScooterState(new TelemetryReading(7L, now, 80, locked,
                0, position == PositionStatus.AT_HUB ? 2L : null, 40, -8, position, false), now);
    }

    private void lockReply(CommandReply.Status status, String reason) {
        when(commands.send(7L, ScooterCommand.LOCK)).thenReturn(CompletableFuture.completedFuture(
                new CommandReply(7L, now, "c-1", ScooterCommand.LOCK, status, reason)));
    }

    @Test
    void locksTheScooterBeforeEndingTheTrip() {
        lockReply(CommandReply.Status.COMPLETED, null);
        when(states.findById(7L)).thenReturn(Optional.of(state(PositionStatus.OUTSIDE_HUB)));

        assertThat(service.endForRider(3L, 1L)).isSameAs(trip);

        InOrder order = inOrder(commands, tripService);
        order.verify(commands).send(7L, ScooterCommand.LOCK);
        order.verify(tripService).endForRider(3L, 1L);
    }

    @Test
    void waitsForTheStoppedPositionAfterTheLock() {
        lockReply(CommandReply.Status.COMPLETED, null);
        when(states.findById(7L)).thenReturn(Optional.of(state(PositionStatus.MOVING)),
                Optional.of(state(PositionStatus.AT_HUB)));

        assertThat(service.endForRider(3L, 1L)).isSameAs(trip);
        verify(states, times(2)).findById(7L);
    }

    @Test
    void scooterStillMovingAfterTheWaitDoesNotEndTheTrip() {
        lockReply(CommandReply.Status.COMPLETED, null);
        when(states.findById(7L)).thenReturn(Optional.of(state(PositionStatus.MOVING)));

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ConflictException.class)
                .hasMessage("Wait for locked, stationary telemetry before ending the trip. The scooter is locked, press End trip again.");
        verify(tripService, never()).endForRider(any(), any());
    }

    @Test
    void endRefusedAfterTheLockTellsTheRiderToPressEndTripAgain() {
        lockReply(CommandReply.Status.COMPLETED, null);
        when(states.findById(7L)).thenReturn(Optional.of(state(PositionStatus.AT_HUB)));
        when(tripService.endForRider(3L, 1L))
                .thenThrow(new ConflictException("Wait for stationary telemetry before ending the trip"));

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ConflictException.class)
                .hasMessage("Wait for stationary telemetry before ending the trip. The scooter is locked, press End trip again.");
        verify(commands).send(7L, ScooterCommand.LOCK);
    }

    @Test
    void waitsForLockedTelemetryWhenTheScooterWasAlreadyStopped() {
        lockReply(CommandReply.Status.COMPLETED, null);
        when(states.findById(7L)).thenReturn(Optional.of(state(PositionStatus.OUTSIDE_HUB, false)),
                Optional.of(state(PositionStatus.OUTSIDE_HUB, true)));

        assertThat(service.endForRider(3L, 1L)).isSameAs(trip);
        verify(states, times(2)).findById(7L);
    }

    @Test
    void stoppedButUnlockedScooterDoesNotEndTheTrip() {
        lockReply(CommandReply.Status.COMPLETED, null);
        when(states.findById(7L)).thenReturn(Optional.of(state(PositionStatus.AT_HUB, false)));

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ConflictException.class)
                .hasMessage("Wait for locked, stationary telemetry before ending the trip. The scooter is locked, press End trip again.");
        verify(tripService, never()).endForRider(any(), any());
    }

    @Test
    void unconfirmedUnlockDoesNotSendALock() {
        trip = new Trip(1L, 7L, now.minusSeconds(600), 1L, 0, 30, BigDecimal.ONE);
        when(trips.findById(3L)).thenReturn(Optional.of(trip));

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ConflictException.class)
                .hasMessage("Wait for the scooter to confirm the unlock before ending the trip");
        verifyNoInteractions(commands, tripService);
    }

    @Test
    void tripWithoutARiderCannotBeEndedByARider() {
        when(trips.findById(3L)).thenReturn(Optional.of(new Trip(7L, now.minusSeconds(600), 1L, 0, 30, BigDecimal.ONE)));

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(commands, tripService);
    }

    @Test
    void refusedLockDoesNotEndTheTrip() {
        lockReply(CommandReply.Status.REJECTED, "UNKNOWN_SCOOTER");

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ConflictException.class)
                .hasMessage("The scooter refused the lock: UNKNOWN_SCOOTER");
        verify(tripService, never()).endForRider(any(), any());
    }

    @Test
    void lockWithoutReplyDoesNotEndTheTrip() {
        when(commands.send(7L, ScooterCommand.LOCK))
                .thenReturn(CompletableFuture.failedFuture(new java.util.concurrent.TimeoutException()));

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ConflictException.class)
                .hasMessage("The scooter did not confirm the lock");
        verify(tripService, never()).endForRider(any(), any());
    }

    @Test
    void anotherRiderCannotLockTheScooter() {
        assertThatThrownBy(() -> service.endForRider(3L, 2L)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(commands);
    }

    @Test
    void endedTripDoesNotLockTheScooter() {
        trip.end(now, state(PositionStatus.AT_HUB), 2L);

        assertThatThrownBy(() -> service.endForRider(3L, 1L)).isInstanceOf(ConflictException.class)
                .hasMessage("Trip has already ended");
        verifyNoInteractions(commands);
    }

    @Test
    void unknownTripIsNotFound() {
        assertThatThrownBy(() -> service.endForRider(99L, 1L)).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(commands);
    }

    @Test
    void damageReportIsPassedOnAfterTheLock() {
        DamageReport damage = new DamageReport("Front brake does not work");
        lockReply(CommandReply.Status.COMPLETED, null);
        when(states.findById(7L)).thenReturn(Optional.of(state(PositionStatus.AT_HUB)));
        when(tripService.endForRider(3L, 1L, damage)).thenReturn(trip);

        assertThat(service.endForRider(3L, 1L, damage)).isSameAs(trip);

        InOrder order = inOrder(commands, tripService);
        order.verify(commands).send(7L, ScooterCommand.LOCK);
        order.verify(tripService).endForRider(3L, 1L, damage);
        verify(tripService, never()).endForRider(3L, 1L);
    }

    @Test
    void refusedLockDoesNotSaveTheDamageReport() {
        lockReply(CommandReply.Status.REJECTED, "SCOOTER_FAULT");

        assertThatThrownBy(() -> service.endForRider(3L, 1L, new DamageReport("Flat tyre")))
                .isInstanceOf(ConflictException.class);
        verify(tripService, never()).endForRider(any(), any(), any());
    }
}

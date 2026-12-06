package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.*;
import org.junit.jupiter.api.*;
import java.time.Instant;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-16")
class TripStartServiceTest {
    private final TripStartTransaction transaction = mock(TripStartTransaction.class);
    private final CommandService commands = mock(CommandService.class);
    private final TripStartService service = new TripStartService(transaction, commands);
    private final Trip trip = mock(Trip.class);

    @BeforeEach
    void setup() {
        when(transaction.prepare(1L, 7L)).thenReturn(trip);
        when(trip.getId()).thenReturn(3L);
        when(transaction.confirm(3L)).thenReturn(trip);
    }

    private CommandReply reply(CommandReply.Status status, String reason) {
        return new CommandReply(7L, Instant.EPOCH, "synthetic", ScooterCommand.UNLOCK, status, reason);
    }

    @Test
    void successIsReturnedOnlyAfterUnlockConfirmation() {
        when(commands.send(7L, ScooterCommand.UNLOCK)).thenReturn(CompletableFuture.completedFuture(
                reply(CommandReply.Status.COMPLETED, null)));
        assertThat(service.start(1L, 7L)).isSameAs(trip);
        var order = inOrder(transaction, commands);
        order.verify(transaction).prepare(1L, 7L);
        order.verify(commands).send(7L, ScooterCommand.UNLOCK);
        order.verify(transaction).confirm(3L);
        verify(transaction, never()).reject(any(), any());
    }

    @Test
    void rejectedUnlockCancelsAndRefundsThePreparedAttempt() {
        when(commands.send(7L, ScooterCommand.UNLOCK)).thenReturn(CompletableFuture.completedFuture(
                reply(CommandReply.Status.REJECTED, "SCOOTER_FAULT")));
        assertThatThrownBy(() -> service.start(1L, 7L)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("SCOOTER_FAULT");
        verify(transaction).reject(3L, "SCOOTER_FAULT");
        verify(transaction, never()).confirm(any());
    }

    @Test
    void uncertainTimeoutKeepsTheAttemptReservedUntilItsPhysicalStateIsKnown() {
        when(commands.send(7L, ScooterCommand.UNLOCK)).thenReturn(CompletableFuture.failedFuture(new TimeoutException()));
        assertThatThrownBy(() -> service.start(1L, 7L)).isInstanceOf(ConflictException.class)
                .hasMessageContaining("Check your active trip");
        verify(transaction, never()).reject(any(), any());
        verify(transaction, never()).confirm(any());
    }

    @Test
    void failedEligibilityDoesNotSendUnlock() {
        when(transaction.prepare(1L, 7L)).thenThrow(new ConflictException("Deposit hold failed"));
        assertThatThrownBy(() -> service.start(1L, 7L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(commands);
    }
}

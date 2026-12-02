package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.StateChangeCause;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-38")
class MaintenanceTicketServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
    private final MaintenanceTicketRepository tickets = mock(MaintenanceTicketRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final BookingService bookings = mock(BookingService.class);
    private final FleetService fleet = mock(FleetService.class);
    private final MaintenanceTicketService service = new MaintenanceTicketService(
            tickets, scooters, bookings, fleet, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void createsOpenTicketAndMovesAvailableScooterToMaintenance() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.AVAILABLE)));
        when(tickets.save(any())).thenAnswer(call -> call.getArgument(0));

        MaintenanceTicket created = service.create(7L, MaintenanceTicketType.REPAIR, "  Brake fault  ",
                MaintenanceTicketPriority.HIGH);

        assertThat(created.getDescription()).isEqualTo("Brake fault");
        assertThat(created.getStatus()).hasToString("OPEN");
        assertThat(created.getSlaDeadline()).isEqualTo(NOW.plusSeconds(4 * 60 * 60));
        verify(fleet).changeStatus(7L, ScooterStatus.MAINTENANCE, StateChangeCause.TICKET);
    }

    @Test
    void reservedScooterIsMovedToMaintenance() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.RESERVED)));
        when(tickets.save(any())).thenAnswer(call -> call.getArgument(0));
        when(bookings.cancelForMaintenance(7L)).thenReturn(true);

        service.create(7L, MaintenanceTicketType.BATTERY_SWAP, "Battery below threshold",
                MaintenanceTicketPriority.MEDIUM);

        verify(bookings).cancelForMaintenance(7L);
        verify(fleet, never()).changeStatus(any(), any(), any());
    }

    @Test
    void reservedScooterWithoutABookingStillMovesToMaintenance() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.RESERVED)));
        when(tickets.save(any())).thenAnswer(call -> call.getArgument(0));
        when(bookings.cancelForMaintenance(7L)).thenReturn(false);

        service.create(7L, MaintenanceTicketType.BATTERY_SWAP, "Battery below threshold",
                MaintenanceTicketPriority.MEDIUM);

        verify(bookings).cancelForMaintenance(7L);
        verify(fleet).changeStatus(7L, ScooterStatus.MAINTENANCE, StateChangeCause.TICKET);
    }

    @Test
    void inUseScooterRemainsInUseUntilItsRideEnds() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.IN_USE)));
        when(tickets.save(any())).thenAnswer(call -> call.getArgument(0));

        service.create(7L, MaintenanceTicketType.REPAIR, "Loose wheel", MaintenanceTicketPriority.LOW);

        verify(fleet, never()).changeStatus(any(), any(), any());
        ArgumentCaptor<MaintenanceTicket> ticket = ArgumentCaptor.forClass(MaintenanceTicket.class);
        verify(tickets).save(ticket.capture());
        assertThat(ticket.getValue().getStatus()).hasToString("OPEN");
    }

    @Test
    void rejectsUnknownOrRetiredScooter() {
        when(scooters.findByIdForUpdate(999L)).thenReturn(Optional.empty());
        when(scooters.findByIdForUpdate(8L)).thenReturn(Optional.of(scooter(ScooterStatus.RETIRED)));

        assertThatThrownBy(() -> service.create(999L, MaintenanceTicketType.REPAIR, "Fault",
                MaintenanceTicketPriority.HIGH)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.create(8L, MaintenanceTicketType.REPAIR, "Fault",
                MaintenanceTicketPriority.HIGH)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(tickets, fleet);
    }

    private Scooter scooter(ScooterStatus status) {
        return new Scooter(7L, "Standard", 1L, status);
    }
}

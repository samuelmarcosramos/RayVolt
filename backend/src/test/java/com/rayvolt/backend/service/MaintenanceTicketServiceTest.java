package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterState;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.model.StateChangeCause;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final BookingService bookings = mock(BookingService.class);
    private final FleetService fleet = mock(FleetService.class);
    private final SseService sse = mock(SseService.class);
    private final MaintenanceTicketService service = new MaintenanceTicketService(
            tickets, users, scooters, states, bookings, fleet, sse, Clock.fixed(NOW, ZoneOffset.UTC));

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
    void alreadyMaintainedScooterStillCancelsItsBooking() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.MAINTENANCE)));
        when(tickets.save(any())).thenAnswer(call -> call.getArgument(0));
        when(bookings.cancelForMaintenance(7L)).thenReturn(true);

        service.create(7L, MaintenanceTicketType.REPAIR, "Reported fault", MaintenanceTicketPriority.HIGH);

        verify(bookings).cancelForMaintenance(7L);
        verify(fleet, never()).changeStatus(any(), any(), any());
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

    @Test
    void publishesUpdatedScooterStateAfterTransactionCommit() {
        Scooter scooter = scooter(ScooterStatus.AVAILABLE);
        ScooterState state = new ScooterState(new TelemetryReading(7L, NOW, 80, true, 0, 1L,
                40, -8, PositionStatus.AT_HUB, false), NOW);
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter));
        when(tickets.save(any())).thenAnswer(call -> call.getArgument(0));
        when(states.findById(7L)).thenReturn(Optional.of(state));
        TransactionSynchronizationManager.initSynchronization();

        try {
            service.create(7L, MaintenanceTicketType.REPAIR, "Brake fault", MaintenanceTicketPriority.HIGH);
            verifyNoInteractions(sse);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(sse).publish(scooter, state);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @Tag("PT-39")
    void listsOnlyTechnicianAccounts() {
        UserAccount technician = mock(UserAccount.class);
        when(technician.getId()).thenReturn(31L);
        when(technician.getName()).thenReturn("Tech One");
        when(users.findByRoleOrderByNameAscIdAsc(Role.TECHNICIAN)).thenReturn(java.util.List.of(technician));

        assertThat(service.technicians())
                .containsExactly(new MaintenanceTicketService.TechnicianOption(31L, "Tech One"));
        verify(users).findByRoleOrderByNameAscIdAsc(Role.TECHNICIAN);
    }

    @Test
    @Tag("PT-39")
    void assignsOpenTicketToTechnicianAccount() {
        MaintenanceTicket ticket = ticket(7L, MaintenanceTicketStatus.OPEN);
        UserAccount technician = mock(UserAccount.class);
        when(technician.getId()).thenReturn(31L);
        when(technician.getRole()).thenReturn(Role.TECHNICIAN);
        when(tickets.findById(7L)).thenReturn(Optional.of(ticket));
        when(users.findById(31L)).thenReturn(Optional.of(technician));
        when(tickets.save(ticket)).thenReturn(ticket);

        assertThat(service.assign(7L, 31L).getAssignedTechnicianId()).isEqualTo(31L);
    }

    @Test
    @Tag("PT-39")
    void rejectsAssignmentToUnknownOrNonOpenTicket() {
        MaintenanceTicket inProgress = mock(MaintenanceTicket.class);
        when(inProgress.getStatus()).thenReturn(MaintenanceTicketStatus.IN_PROGRESS);
        when(tickets.findById(7L)).thenReturn(Optional.empty());
        when(tickets.findById(8L)).thenReturn(Optional.of(inProgress));
        when(tickets.findById(9L)).thenReturn(Optional.of(ticket(9L, MaintenanceTicketStatus.OPEN)));
        UserAccount operator = mock(UserAccount.class);
        when(operator.getRole()).thenReturn(Role.OPERATOR);
        when(users.findById(99L)).thenReturn(Optional.of(operator));

        assertThatThrownBy(() -> service.assign(7L, 31L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.assign(8L, 31L)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.assign(9L, 99L)).isInstanceOf(NotFoundException.class);
        verify(tickets, never()).save(any());
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private Scooter scooter(ScooterStatus status) {
        return new Scooter(7L, "Standard", 1L, status);
    }

    private MaintenanceTicket ticket(Long id, MaintenanceTicketStatus status) {
        MaintenanceTicket ticket = new MaintenanceTicket(id, 7L, MaintenanceTicketType.REPAIR, "Brake fault",
                MaintenanceTicketPriority.HIGH, NOW);
        return ticket;
    }
}

package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.CommandReply;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterState;
import com.rayvolt.backend.model.ScooterCommand;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.StaffAccount;
import com.rayvolt.backend.model.StaffAccountRole;
import com.rayvolt.backend.model.StateChangeCause;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.StaffAccountRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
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
    private final StaffAccountRepository staff = mock(StaffAccountRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final BookingService bookings = mock(BookingService.class);
    private final FleetService fleet = mock(FleetService.class);
    private final SseService sse = mock(SseService.class);
    private final CommandService commands = mock(CommandService.class);
    private final MaintenanceTicketService service = new MaintenanceTicketService(
            tickets, staff, scooters, hubs, states, bookings, fleet, sse, commands,
            Clock.fixed(NOW, ZoneOffset.UTC));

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
        StaffAccount technician = new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN);
        when(staff.findByRoleOrderByDisplayName(StaffAccountRole.TECHNICIAN)).thenReturn(java.util.List.of(technician));

        assertThat(service.technicians())
                .containsExactly(new MaintenanceTicketService.TechnicianOption(31L, "Tech One"));
        verify(staff).findByRoleOrderByDisplayName(StaffAccountRole.TECHNICIAN);
    }

    @Test
    @Tag("PT-39")
    void assignsOpenTicketToTechnicianAccount() {
        MaintenanceTicket ticket = ticket(7L);
        StaffAccount technician = new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN);
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.of(ticket));
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN)).thenReturn(Optional.of(technician));
        when(tickets.save(ticket)).thenReturn(ticket);

        assertThat(service.assign(7L, 31L).getAssignedTechnicianId()).isEqualTo(31L);
    }

    @Test
    @Tag("PT-39")
    void rejectsAssignmentToUnknownOrNonOpenTicket() {
        MaintenanceTicket inProgress = mock(MaintenanceTicket.class);
        when(inProgress.getStatus()).thenReturn(MaintenanceTicketStatus.IN_PROGRESS);
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        when(tickets.findByIdForUpdate(8L)).thenReturn(Optional.of(inProgress));
        when(tickets.findByIdForUpdate(9L)).thenReturn(Optional.of(ticket(9L)));
        when(staff.findByIdAndRole(99L, StaffAccountRole.TECHNICIAN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assign(7L, 31L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.assign(8L, 31L)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.assign(9L, 99L)).isInstanceOf(NotFoundException.class);
        verify(tickets, never()).save(any());
    }

    @Test
    @Tag("PT-40")
    void technicianSeesOnlyTheirUnfinishedTicketsWithScooterAndHubDetails() {
        MaintenanceTicket ticket = ticket(7L);
        ticket.assignToTechnician(31L);
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN)));
        when(tickets.findByAssignedTechnicianIdAndStatusNotOrderBySlaDeadlineAsc(31L, MaintenanceTicketStatus.CLOSED))
                .thenReturn(java.util.List.of(ticket));
        when(scooters.findById(7L)).thenReturn(Optional.of(scooter(ScooterStatus.MAINTENANCE)));
        when(hubs.findById(1L)).thenReturn(Optional.of(new Hub(1L, "Main Gate", 20, 40.0, -8.0)));

        assertThat(service.assignedTickets(31L))
                .containsExactly(new MaintenanceTicketService.TechnicianTicket(7L, 7L, "Standard", "Main Gate",
                        MaintenanceTicketType.REPAIR, MaintenanceTicketPriority.HIGH,
                        ticket.getSlaDeadline(), MaintenanceTicketStatus.OPEN, "Brake fault", 31L));
        verify(tickets).findByAssignedTechnicianIdAndStatusNotOrderBySlaDeadlineAsc(
                31L, MaintenanceTicketStatus.CLOSED);
    }

    @Test
    @Tag("PT-40")
    void onlyAssignedTechnicianCanMoveOpenTicketToInProgress() {
        MaintenanceTicket ticket = ticket(7L);
        ticket.assignToTechnician(31L);
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN)));
        when(staff.findByIdAndRole(32L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(32L, "Tech Two", StaffAccountRole.TECHNICIAN)));
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);

        assertThat(service.startWork(7L, 31L).getStatus()).isEqualTo(MaintenanceTicketStatus.IN_PROGRESS);

        assertThatThrownBy(() -> service.startWork(7L, 32L)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @Tag("PT-40")
    void nonTechnicianCannotAccessTechnicianQueue() {
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.assignedTickets(31L)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(tickets);
    }

    @Test
    @Tag("PT-41")
    void closesTicketAndReturnsEligibleScooterToAvailableAfterCommit() {
        MaintenanceTicket ticket = assignedInProgressTicket(7L, 31L, false);
        Scooter scooter = scooter(ScooterStatus.MAINTENANCE);
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN)));
        when(tickets.findScooterIdById(7L)).thenReturn(Optional.of(7L));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter));
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);
        when(fleet.changeStatus(7L, ScooterStatus.AVAILABLE, StateChangeCause.TICKET)).thenReturn(scooter);
        when(states.findById(7L)).thenReturn(Optional.empty());
        TransactionSynchronizationManager.initSynchronization();

        try {
            MaintenanceTicket closed = service.close(7L, 31L, "Brake pads replaced");
            assertThat(closed.getStatus()).isEqualTo(MaintenanceTicketStatus.CLOSED);
            assertThat(closed.getCloseNote()).isEqualTo("Brake pads replaced");
            assertThat(closed.getClosedAt()).isEqualTo(NOW);
            assertThat(closed.isClosedLate()).isFalse();
            verify(fleet).changeStatus(7L, ScooterStatus.AVAILABLE, StateChangeCause.TICKET);
            verifyNoInteractions(sse);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(sse).publish(scooter, null);
            verify(commands, never()).send(any(), any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @Tag("PT-41")
    void leavesScooterInMaintenanceWhileAnotherTicketIsOpen() {
        MaintenanceTicket ticket = assignedInProgressTicket(7L, 31L, false);
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN)));
        when(tickets.findScooterIdById(7L)).thenReturn(Optional.of(7L));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.MAINTENANCE)));
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.of(ticket));
        when(tickets.existsByScooterIdAndStatusNot(7L, MaintenanceTicketStatus.CLOSED)).thenReturn(true);

        service.close(7L, 31L, "Completed repair");

        verify(fleet, never()).changeStatus(any(), any(), any());
    }

    @Test
    @Tag("PT-41")
    void leavesRetiredScooterRetiredWhenTicketCloses() {
        MaintenanceTicket ticket = assignedInProgressTicket(7L, 31L, false);
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN)));
        when(tickets.findScooterIdById(7L)).thenReturn(Optional.of(7L));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.RETIRED)));
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.of(ticket));

        service.close(7L, 31L, "Retired unit checked");

        verify(fleet, never()).changeStatus(any(), any(), any());
    }

    @Test
    @Tag("PT-41")
    void marksLateClosureAndSendsClearFaultAfterCommitForFaultTicket() {
        MaintenanceTicket ticket = assignedInProgressTicket(7L, 31L, true);
        Scooter scooter = scooter(ScooterStatus.MAINTENANCE);
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN)));
        when(tickets.findScooterIdById(7L)).thenReturn(Optional.of(7L));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter));
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);
        when(fleet.changeStatus(7L, ScooterStatus.AVAILABLE, StateChangeCause.TICKET)).thenReturn(scooter);
        when(commands.send(7L, ScooterCommand.CLEAR_FAULT))
                .thenReturn(CompletableFuture.completedFuture(new CommandReply(7L, NOW, "id",
                        ScooterCommand.CLEAR_FAULT, CommandReply.Status.COMPLETED, null)));
        MaintenanceTicketService lateService = new MaintenanceTicketService(
                tickets, staff, scooters, hubs, states, bookings, fleet, sse, commands,
                Clock.fixed(NOW.plusSeconds(5 * 60 * 60), ZoneOffset.UTC));
        TransactionSynchronizationManager.initSynchronization();

        try {
            MaintenanceTicket closed = lateService.close(7L, 31L, "Repaired faulty brake");
            assertThat(closed.isClosedLate()).isTrue();
            assertThat(closed.isFaultRelated()).isTrue();
            verify(commands, never()).send(any(), any());
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            verify(commands).send(7L, ScooterCommand.CLEAR_FAULT);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @Tag("PT-41")
    void clearsFaultReportedAfterTheTicketWasCreated() {
        MaintenanceTicket ticket = assignedInProgressTicket(7L, 31L, false);
        ScooterState currentFault = new ScooterState(new TelemetryReading(7L, NOW, 80, true, 0, 1L,
                40, -8, PositionStatus.AT_HUB, true), NOW);
        when(staff.findByIdAndRole(31L, StaffAccountRole.TECHNICIAN))
                .thenReturn(Optional.of(new StaffAccount(31L, "Tech One", StaffAccountRole.TECHNICIAN)));
        when(tickets.findScooterIdById(7L)).thenReturn(Optional.of(7L));
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter(ScooterStatus.MAINTENANCE)));
        when(tickets.findByIdForUpdate(7L)).thenReturn(Optional.of(ticket));
        when(tickets.save(ticket)).thenReturn(ticket);
        when(tickets.existsByScooterIdAndStatusNot(7L, MaintenanceTicketStatus.CLOSED)).thenReturn(false);
        when(states.findById(7L)).thenReturn(Optional.of(currentFault));
        when(fleet.changeStatus(7L, ScooterStatus.AVAILABLE, StateChangeCause.TICKET))
                .thenReturn(scooter(ScooterStatus.AVAILABLE));
        when(commands.send(7L, ScooterCommand.CLEAR_FAULT))
                .thenReturn(CompletableFuture.completedFuture(new CommandReply(7L, NOW, "id",
                        ScooterCommand.CLEAR_FAULT, CommandReply.Status.COMPLETED, null)));

        service.close(7L, 31L, "Repaired reported fault");

        verify(commands).send(7L, ScooterCommand.CLEAR_FAULT);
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

    private MaintenanceTicket ticket(Long id) {
        return new MaintenanceTicket(id, 7L, MaintenanceTicketType.REPAIR, "Brake fault",
                MaintenanceTicketPriority.HIGH, NOW);
    }

    private MaintenanceTicket assignedInProgressTicket(Long id, Long technicianId, boolean faultRelated) {
        MaintenanceTicket ticket = ticket(id);
        ticket.assignToTechnician(technicianId);
        ticket.startWork();
        if (faultRelated) {
            ticket.markFaultRelated();
        }
        return ticket;
    }
}

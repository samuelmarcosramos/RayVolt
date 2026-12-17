package com.rayvolt.backend.service;

import io.swagger.v3.oas.annotations.media.Schema;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.DamageStatus;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterCommand;
import com.rayvolt.backend.model.ScooterState;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.model.StateChangeCause;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MaintenanceTicketService {
    private static final Logger LOG = LoggerFactory.getLogger(MaintenanceTicketService.class);
    private final MaintenanceTicketRepository tickets;
    private final UserAccountRepository users;
    private final ScooterRepository scooters;
    private final HubRepository hubs;
    private final ScooterStateRepository states;
    private final BookingService bookings;
    private final FleetService fleet;
    private final SseService sse;
    private final CommandService commands;
    private final TripRepository trips;
    private final PaymentGateway payments;
    private final Clock clock;
    private final BusinessEvents events;
    private final WorkerWalletService wallet;

    public MaintenanceTicketService(MaintenanceTicketRepository tickets, UserAccountRepository users,
            ScooterRepository scooters, HubRepository hubs,
            ScooterStateRepository states, BookingService bookings, FleetService fleet, SseService sse,
            CommandService commands, TripRepository trips, PaymentGateway payments, Clock clock,
            BusinessEvents events) {
        this(tickets, users, scooters, hubs, states, bookings, fleet, sse, commands, trips, payments, clock, events, null);
    }

    @Autowired
    public MaintenanceTicketService(MaintenanceTicketRepository tickets, UserAccountRepository users,
            ScooterRepository scooters, HubRepository hubs,
            ScooterStateRepository states, BookingService bookings, FleetService fleet, SseService sse,
            CommandService commands, TripRepository trips, PaymentGateway payments, Clock clock,
            BusinessEvents events, WorkerWalletService wallet) {
        this.tickets = tickets;
        this.users = users;
        this.scooters = scooters;
        this.hubs = hubs;
        this.states = states;
        this.bookings = bookings;
        this.fleet = fleet;
        this.sse = sse;
        this.commands = commands;
        this.trips = trips;
        this.payments = payments;
        this.clock = clock;
        this.events = events;
        this.wallet = wallet;
    }

    @Transactional
    public MaintenanceTicket create(Long scooterId, MaintenanceTicketType type, String description,
            MaintenanceTicketPriority priority) {
        return create(scooterId, type, description, priority, null);
    }

    @Transactional
    public MaintenanceTicket createFromDamageReport(Long tripId, Long scooterId, String description) {
        return create(scooterId, MaintenanceTicketType.REPAIR, description, MaintenanceTicketPriority.MEDIUM, tripId);
    }

    private MaintenanceTicket create(Long scooterId, MaintenanceTicketType type, String description,
            MaintenanceTicketPriority priority, Long tripId) {
        Scooter scooter = scooters.findByIdForUpdate(scooterId)
                .orElseThrow(() -> new NotFoundException("Scooter not found"));
        if (scooter.getStatus() == ScooterStatus.RETIRED) {
            throw new ConflictException("A ticket cannot be opened for a retired scooter");
        }

        ScooterState state = states.findById(scooterId).orElse(null);
        MaintenanceTicket newTicket = new MaintenanceTicket(null, scooterId, type, description, priority,
                clock.instant());
        if (state != null && state.isFault()) {
            newTicket.markFaultRelated();
        }
        if (tripId != null) {
            newTicket.reportedFromTrip(tripId);
        }
        MaintenanceTicket ticket = tickets.save(newTicket);
        boolean bookingCancelled = false;
        if (scooter.getStatus() == ScooterStatus.RESERVED || scooter.getStatus() == ScooterStatus.MAINTENANCE) {
            bookingCancelled = bookings.cancelForMaintenance(scooterId);
        }
        if (scooter.getStatus() == ScooterStatus.AVAILABLE
                || (scooter.getStatus() == ScooterStatus.RESERVED && !bookingCancelled)) {
            fleet.changeStatus(scooterId, ScooterStatus.MAINTENANCE, StateChangeCause.TICKET);
        }
        AfterCommit.run(() -> {
            try {
                sse.publish(scooter, states.findById(scooterId).orElse(null));
            } catch (RuntimeException exception) {
                LOG.warn("Could not publish maintenance ticket scooter state: {}", exception.getMessage());
            }
        });
        events.count(BusinessEvents.Event.TICKET_OPENED);
        return ticket;
    }

    @Transactional(readOnly = true)
    public List<MaintenanceTicket> openTickets() {
        return tickets.findByStatusNotOrderBySlaDeadlineAsc(MaintenanceTicketStatus.CLOSED);
    }

    @Transactional(readOnly = true)
    public List<TechnicianOption> technicians() {
        return users.findByRoleOrderByNameAscIdAsc(Role.TECHNICIAN).stream()
                .map(account -> new TechnicianOption(account.getId(), account.getName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TechnicianTicket> assignedTickets(Long technicianId) {
        requireTechnician(technicianId);
        return tickets.findByAssignedTechnicianIdAndStatusNotOrderBySlaDeadlineAsc(
                        technicianId, MaintenanceTicketStatus.CLOSED).stream()
                .map(ticket -> {
                    Scooter scooter = scooters.findById(ticket.getScooterId())
                            .orElseThrow(() -> new NotFoundException("Scooter not found"));
                    Hub hub = hubs.findById(scooter.getHubId())
                            .orElseThrow(() -> new NotFoundException("Hub not found"));
                    BigDecimal maxDamageFee = ticket.getDamageStatus() == DamageStatus.PENDING
                            ? trips.findById(ticket.getTripId()).map(Trip::maxDamageFee).orElse(null)
                            : null;
                    return new TechnicianTicket(ticket.getId(), scooter.getId(), scooter.getType(), hub.getName(),
                            ticket.getType(), ticket.getPriority(), ticket.getSlaDeadline(), ticket.getStatus(),
                            ticket.getDescription(), ticket.getAssignedTechnicianId(), ticket.getDamageStatus(),
                            maxDamageFee);
                })
                .toList();
    }

    @Transactional
    public MaintenanceTicket startWork(Long ticketId, Long technicianId) {
        requireTechnician(technicianId);
        MaintenanceTicket ticket = tickets.findByIdForUpdate(ticketId)
                .orElseThrow(() -> new NotFoundException("Maintenance ticket not found"));
        if (!technicianId.equals(ticket.getAssignedTechnicianId())) {
            throw new ForbiddenException("Ticket is not assigned to this technician");
        }
        ticket.startWork();
        return tickets.save(ticket);
    }

    @Transactional
    public MaintenanceTicket close(Long ticketId, Long technicianId, String note) {
        requireTechnician(technicianId);
        Long scooterId = tickets.findScooterIdById(ticketId)
                .orElseThrow(() -> new NotFoundException("Maintenance ticket not found"));
        Scooter scooter = scooters.findByIdForUpdate(scooterId)
                .orElseThrow(() -> new NotFoundException("Scooter not found"));
        MaintenanceTicket ticket = tickets.findByIdForUpdate(ticketId)
                .orElseThrow(() -> new NotFoundException("Maintenance ticket not found"));
        if (!technicianId.equals(ticket.getAssignedTechnicianId())) {
            throw new ForbiddenException("Ticket is not assigned to this technician");
        }

        ticket.close(note, clock.instant());
        MaintenanceTicket closed = tickets.save(ticket);
        ScooterState state = states.findById(scooterId).orElse(null);
        boolean anotherTicketOpen = tickets.existsByScooterIdAndStatusNot(
                scooterId, MaintenanceTicketStatus.CLOSED);
        if (scooter.getStatus() == ScooterStatus.MAINTENANCE && !anotherTicketOpen) {
            Scooter changed = fleet.changeStatus(scooter.getId(), ScooterStatus.AVAILABLE, StateChangeCause.TICKET);
            AfterCommit.run(() -> publishScooterState(changed));
        }
        if (ticket.isFaultRelated() || (state != null && state.isFault())) {
            AfterCommit.run(() -> clearFault(scooterId));
        }
        events.count(BusinessEvents.Event.TICKET_CLOSED);
        return closed;
    }

    @Transactional
    public MaintenanceTicket confirmDamage(Long ticketId, Long technicianId, BigDecimal fee) {
        MaintenanceTicket ticket = decideDamage(ticketId, technicianId, true);
        Trip trip = damagedTrip(ticket);
        trip.chargeDamage(fee);
        settle(trip);
        if (wallet != null) wallet.chargeAdditionalPenalty(trip.getRiderId(), trip, fee);
        events.count(BusinessEvents.Event.DAMAGE_CONFIRMED);
        return tickets.save(ticket);
    }

    @Transactional
    public MaintenanceTicket rejectDamage(Long ticketId, Long technicianId) {
        MaintenanceTicket ticket = decideDamage(ticketId, technicianId, false);
        settle(damagedTrip(ticket));
        return tickets.save(ticket);
    }

    private Trip damagedTrip(MaintenanceTicket ticket) {
        return trips.findByIdForUpdate(ticket.getTripId())
                .orElseThrow(() -> new NotFoundException("Trip not found"));
    }

    private void settle(Trip trip) {
        trip.settleDeposit(payments.settle(trip.getId(), trip.getTotalCharge()));
        trips.save(trip);
    }

    private MaintenanceTicket decideDamage(Long ticketId, Long technicianId, boolean confirmed) {
        requireTechnician(technicianId);
        MaintenanceTicket ticket = tickets.findByIdForUpdate(ticketId)
                .orElseThrow(() -> new NotFoundException("Maintenance ticket not found"));
        if (!technicianId.equals(ticket.getAssignedTechnicianId())) {
            throw new ForbiddenException("Ticket is not assigned to this technician");
        }
        ticket.decideDamage(confirmed);
        return ticket;
    }

    @Transactional
    public MaintenanceTicket assign(Long ticketId, Long technicianId) {
        MaintenanceTicket ticket = tickets.findByIdForUpdate(ticketId)
                .orElseThrow(() -> new NotFoundException("Maintenance ticket not found"));
        if (ticket.getStatus() != MaintenanceTicketStatus.OPEN) {
            throw new ConflictException("Only open tickets can be assigned");
        }
        UserAccount technician = users.findById(technicianId)
                .filter(account -> account.getRole() == Role.TECHNICIAN)
                .orElseThrow(() -> new NotFoundException("Technician account not found"));
        ticket.assignToTechnician(technician.getId());
        return tickets.save(ticket);
    }

    private void requireTechnician(Long technicianId) {
        UserAccount user = users.findById(technicianId)
                .orElseThrow(() -> new ForbiddenException("Technician account is required"));
        if (user.getRole() != Role.TECHNICIAN) {
            throw new ForbiddenException("Technician account is required");
        }
    }

    private void publishScooterState(Scooter scooter) {
        try {
            sse.publish(scooter, states.findById(scooter.getId()).orElse(null));
        } catch (RuntimeException exception) {
            LOG.warn("Could not publish maintenance ticket scooter state: {}", exception.getMessage());
        }
    }

    private void clearFault(Long scooterId) {
        commands.send(scooterId, ScooterCommand.CLEAR_FAULT).whenComplete((reply, error) -> {
            if (error != null) {
                LOG.warn("Could not send CLEAR_FAULT to scooter {}: {}", scooterId, error.getMessage());
            } else if (reply.rejected()) {
                LOG.warn("Scooter {} rejected CLEAR_FAULT: {}", scooterId, reply.reason());
            }
        });
    }

    @Schema(description = "A technician account to assign tickets to", example = """
            {"id": 6, "displayName": "Rui Lopes"}""")
    public record TechnicianOption(Long id, String displayName) {
    }

    @Schema(description = "A ticket of the logged-in technician with its scooter and hub", example = """
            {"id": 31, "scooterId": 12, "scooterType": "Standard", "hubName": "North Gate", "type": "REPAIR", "priority": "HIGH", "slaDeadline": "2026-12-10T13:15:00Z", "status": "OPEN", "description": "Rear brake is loose", "assignedTechnicianId": 6}""")
    public record TechnicianTicket(Long id, Long scooterId, String scooterType, String hubName,
            MaintenanceTicketType type, MaintenanceTicketPriority priority, Instant slaDeadline,
            MaintenanceTicketStatus status, String description, Long assignedTechnicianId, DamageStatus damageStatus,
            BigDecimal maxDamageFee) {
    }
}

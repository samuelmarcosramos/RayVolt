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
import com.rayvolt.backend.repository.ScooterStateRepository;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MaintenanceTicketService {
    private static final Logger LOG = LoggerFactory.getLogger(MaintenanceTicketService.class);
    private final MaintenanceTicketRepository tickets;
    private final ScooterRepository scooters;
    private final ScooterStateRepository states;
    private final BookingService bookings;
    private final FleetService fleet;
    private final SseService sse;
    private final Clock clock;

    public MaintenanceTicketService(MaintenanceTicketRepository tickets, ScooterRepository scooters,
            ScooterStateRepository states, BookingService bookings, FleetService fleet, SseService sse, Clock clock) {
        this.tickets = tickets;
        this.scooters = scooters;
        this.states = states;
        this.bookings = bookings;
        this.fleet = fleet;
        this.sse = sse;
        this.clock = clock;
    }

    @Transactional
    public MaintenanceTicket create(Long scooterId, MaintenanceTicketType type, String description,
            MaintenanceTicketPriority priority) {
        Scooter scooter = scooters.findByIdForUpdate(scooterId)
                .orElseThrow(() -> new NotFoundException("Scooter not found"));
        if (scooter.getStatus() == ScooterStatus.RETIRED) {
            throw new ConflictException("A ticket cannot be opened for a retired scooter");
        }

        MaintenanceTicket ticket = tickets.save(
                new MaintenanceTicket(null, scooterId, type, description, priority, clock.instant()));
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
        return ticket;
    }
}

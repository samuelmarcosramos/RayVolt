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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MaintenanceTicketService {
    private final MaintenanceTicketRepository tickets;
    private final ScooterRepository scooters;
    private final BookingService bookings;
    private final FleetService fleet;
    private final Clock clock;

    public MaintenanceTicketService(MaintenanceTicketRepository tickets, ScooterRepository scooters,
            BookingService bookings, FleetService fleet, Clock clock) {
        this.tickets = tickets;
        this.scooters = scooters;
        this.bookings = bookings;
        this.fleet = fleet;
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
        if (scooter.getStatus() == ScooterStatus.RESERVED && bookings.cancelForMaintenance(scooterId)) {
            return ticket;
        }
        if (scooter.getStatus() == ScooterStatus.AVAILABLE || scooter.getStatus() == ScooterStatus.RESERVED) {
            fleet.changeStatus(scooterId, ScooterStatus.MAINTENANCE, StateChangeCause.TICKET);
        }
        return ticket;
    }
}

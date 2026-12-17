package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;

@Service
public class TripService {
    private final TripRepository trips;
    private final ScooterRepository scooters;
    private final ScooterStateRepository states;
    private final HubRepository hubs;
    private final ScooterLifecycleService lifecycle;
    private final SseService sse;
    private final MaintenanceTicketService tickets;
    private final Clock clock;
    private final PaymentGateway deposits;
    private final ClientPricingService pricing;
    private final BusinessEvents events;
    private final WorkerWalletService wallet;

    public TripService(TripRepository trips, ScooterRepository scooters, ScooterStateRepository states,
            HubRepository hubs, ScooterLifecycleService lifecycle,
            SseService sse, MaintenanceTicketService tickets, Clock clock, PaymentGateway deposits,
            ClientPricingService pricing, BusinessEvents events) {
        this(trips, scooters, states, hubs, lifecycle, sse, tickets, clock, deposits, pricing, events, null);
    }

    @Autowired
    public TripService(TripRepository trips, ScooterRepository scooters, ScooterStateRepository states,
            HubRepository hubs, ScooterLifecycleService lifecycle,
            SseService sse, MaintenanceTicketService tickets, Clock clock, PaymentGateway deposits,
            ClientPricingService pricing, BusinessEvents events, WorkerWalletService wallet) {
        this.trips = trips;
        this.scooters = scooters;
        this.states = states;
        this.hubs = hubs;
        this.lifecycle = lifecycle;
        this.sse = sse;
        this.tickets = tickets;
        this.clock = clock;
        this.deposits = deposits;
        this.pricing = pricing;
        this.events = events;
        this.wallet = wallet;
    }

    @Transactional
    public Trip endForRider(Long id, Long riderId) {
        requireRider(id, riderId);
        return end(id);
    }

    @Transactional
    public Trip endForRider(Long id, Long riderId, DamageReport damage) {
        requireRider(id, riderId);
        Long scooterId = trips.findScooterIdById(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        tickets.createFromDamageReport(id, scooterId, damage.description());
        return end(id, false);
    }

    private void requireRider(Long id, Long riderId) {
        Long owner = trips.findRiderIdById(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        if (!owner.equals(riderId)) throw new ForbiddenException("Only the rider can end this trip");
    }

    @Transactional
    public Trip end(Long id) { return end(id, true); }

    private Trip end(Long id, boolean settleDeposit) {
        Long scooterId = trips.findScooterIdById(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        Scooter scooter = scooters.findByIdForUpdate(scooterId)
                .orElseThrow(() -> new NotFoundException("Scooter not found"));
        // Lock the scooter first, matching telemetry updates and other fleet operations.
        Trip trip = trips.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        trip.requireActive();
        if (scooter.getStatus() != ScooterStatus.IN_USE) {
            throw new ConflictException("Scooter is not in use");
        }
        ScooterState state = states.findById(scooter.getId())
                .orElseThrow(() -> new ConflictException("Trip cannot end without telemetry"));
        if (state.getReadingAt().isBefore(trip.getStartedAt())) {
            throw new ConflictException("Trip requires telemetry from the current ride");
        }
        if (state.getPositionStatus() == PositionStatus.MOVING) {
            throw new ConflictException("Wait for stationary telemetry before ending the trip");
        }
        Long hubId = state.getPositionStatus() == PositionStatus.AT_HUB ? state.getHubId() : null;
        if (hubId != null && !hubs.existsById(hubId)) {
            throw new ConflictException("Telemetry references an unknown hub");
        }
        if (state.getPositionStatus() == PositionStatus.AT_HUB && hubId == null) {
            throw new ConflictException("Telemetry hub is missing");
        }
        var clientRate = pricing.lockedRate();
        trip.end(clock.instant(), state, hubId, clientRate);
        if (settleDeposit) trip.settleDeposit(deposits.settle(id, trip.getTotalCharge()));
        if (wallet != null) wallet.chargePenalty(trip.getRiderId(), trip, trip.getTotalCharge());
        lifecycle.changeStatus(scooter.getId(), state.isFault() ? ScooterStatus.MAINTENANCE
                : ScooterStatus.AVAILABLE, state.isFault() ? StateChangeCause.TELEMETRY : StateChangeCause.USER);
        Trip saved = trips.save(trip);
        AfterCommit.run(() -> sse.publish(scooter, state));
        events.count(BusinessEvents.Event.TRIP_ENDED);
        return saved;
    }
}

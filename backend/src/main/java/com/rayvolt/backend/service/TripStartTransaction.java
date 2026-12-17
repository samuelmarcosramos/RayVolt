package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Clock;
import java.time.Instant;

@Service
public class TripStartTransaction {
    private final TripRepository trips;
    private final TripRiderRepository riders;
    private final TripPolicyRepository policies;
    private final TripBookingRepository bookings;
    private final ScooterRepository scooters;
    private final ScooterStateRepository states;
    private final ScooterLifecycleService lifecycle;
    private final PaymentGateway deposits;
    private final SseService sse;
    private final Clock clock;
    private final TripRulesService rules;
    private final BusinessEvents events;
    private final WorkerWalletService wallet;

    public TripStartTransaction(TripRepository trips, TripRiderRepository riders, TripPolicyRepository policies,
            TripBookingRepository bookings, ScooterRepository scooters, ScooterStateRepository states,
            ScooterLifecycleService lifecycle, PaymentGateway deposits,
            SseService sse, Clock clock, TripRulesService rules, BusinessEvents events) {
        this(trips, riders, policies, bookings, scooters, states, lifecycle, deposits, sse, clock, rules, events, null);
    }

    @Autowired
    public TripStartTransaction(TripRepository trips, TripRiderRepository riders, TripPolicyRepository policies,
            TripBookingRepository bookings, ScooterRepository scooters, ScooterStateRepository states,
            ScooterLifecycleService lifecycle, PaymentGateway deposits,
            SseService sse, Clock clock, TripRulesService rules, BusinessEvents events, WorkerWalletService wallet) {
        this.trips = trips;
        this.riders = riders;
        this.policies = policies;
        this.bookings = bookings;
        this.scooters = scooters;
        this.states = states;
        this.lifecycle = lifecycle;
        this.deposits = deposits;
        this.sse = sse;
        this.clock = clock;
        this.rules = rules;
        this.events = events;
        this.wallet = wallet;
    }

    @Transactional
    public Trip prepare(Long riderId, Long scooterId) {
        TripRider rider = riders.findByIdForUpdate(riderId)
                .orElseThrow(() -> new ForbiddenException("Rider account not found"));
        TripPolicy policy = policies.findById(rider.getCategory())
                .orElseThrow(() -> new ForbiddenException("No trip policy configured for this rider category"));
        TripRules snapshot = rules.current();
        Instant now = clock.instant();
        rider.requireActive(now.atZone(policy.zone()).toLocalDate());
        if (wallet != null) {
            wallet.requireNoPendingCharges(riderId);
        }
        if (trips.existsByRiderIdAndEndedAtIsNull(riderId)) {
            throw new ConflictException("Rider already has an active trip");
        }
        Scooter scooter = scooters.findByIdForUpdate(scooterId)
                .orElseThrow(() -> new NotFoundException("Scooter not found"));
        requireAvailable(scooter, riderId, now);
        ScooterState state = states.findById(scooterId)
                .orElseThrow(() -> new ConflictException("Current scooter telemetry is required"));
        state.requireReadyAtHub(scooter.getHubId());
        policy.requireAllowed(now, scooter.getType(), state.getBattery(), snapshot.getValues().minimumBattery());
        if (trips.existsByScooterIdAndEndedAtIsNull(scooterId)) {
            throw new ConflictException("Scooter already has an active trip");
        }
        boolean depositRequired = rider.getCategory().requiresDeposit() && snapshot.getValues().depositAmount().signum() > 0;
        DepositHold hold = depositRequired ? deposits.hold(riderId, snapshot.getValues().depositAmount()) : null;
        Trip trip = trips.save(new Trip(riderId, scooterId, now, state.getHubId(), state.getOdometerKm(),
                policy.getMaxMinutes(), snapshot));
        if (hold != null) {
            deposits.attach(hold, trip.getId());
        }
        lifecycle.changeStatus(scooterId, ScooterStatus.IN_USE, StateChangeCause.USER);
        bookings.findById(scooterId).ifPresent(bookings::delete);
        AfterCommit.run(() -> sse.publish(scooter, state));
        return trip;
    }

    private void requireAvailable(Scooter scooter, Long riderId, Instant now) {
        if (scooter.getStatus() != ScooterStatus.AVAILABLE && scooter.getStatus() != ScooterStatus.RESERVED) {
            throw new ConflictException("Scooter must be available or reserved by this rider");
        }
        if (scooter.getStatus() == ScooterStatus.RESERVED) {
            bookings.findById(scooter.getId())
                    .orElseThrow(() -> new ConflictException("Scooter reservation not found"))
                    .requireOwnedBy(riderId, now);
        }
        for (TripBooking booking : bookings.findByRiderIdAndExpiresAtAfter(riderId, now)) {
            if (!booking.getScooterId().equals(scooter.getId())) {
                throw new ConflictException("Rider has a booking for another scooter");
            }
        }
    }

    @Transactional
    public Trip confirm(Long id) {
        Trip trip = trips.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        trip.confirmUnlock();
        events.count(BusinessEvents.Event.TRIP_STARTED);
        return trips.save(trip);
    }

    @Transactional
    public void reject(Long id, String reason) {
        Long riderId = trips.findRiderIdById(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        Long scooterId = trips.findScooterIdById(id).orElseThrow();
        riders.findByIdForUpdate(riderId).orElseThrow(() -> new NotFoundException("Rider not found"));
        Scooter scooter = scooters.findByIdForUpdate(scooterId).orElseThrow();
        Trip trip = trips.findByIdForUpdate(id).orElseThrow();
        if (trip.getCancelledAt() != null || trip.getEndedAt() != null) return;
        trip.cancel(clock.instant(), reason);
        trips.save(trip);
        deposits.release(id);
        ScooterState state = states.findById(scooter.getId()).orElse(null);
        if (scooter.getStatus() == ScooterStatus.IN_USE) {
            boolean fault = "SCOOTER_FAULT".equals(reason) || state != null && state.isFault();
            lifecycle.changeStatus(scooter.getId(), fault ? ScooterStatus.MAINTENANCE : ScooterStatus.AVAILABLE,
                    fault ? StateChangeCause.TELEMETRY : StateChangeCause.USER);
        }
        AfterCommit.run(() -> sse.publish(scooter, state));
    }
}

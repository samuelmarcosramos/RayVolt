package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.CommandReply;
import com.rayvolt.backend.model.DamageReport;
import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.ScooterCommand;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.repository.ScooterStateRepository;
import com.rayvolt.backend.repository.TripRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

@Service
public class TripEndService {
    private static final Duration POLL = Duration.ofMillis(100);
    private static final String LOCKED_RETRY = " The scooter is locked, press End trip again.";
    private final TripRepository trips;
    private final ScooterStateRepository states;
    private final CommandService commands;
    private final TripService tripService;
    private final Duration stopWait;

    public TripEndService(TripRepository trips, ScooterStateRepository states, CommandService commands,
            TripService tripService, @Value("${rayvolt.trips.stop-wait}") Duration stopWait) {
        this.trips = trips;
        this.states = states;
        this.commands = commands;
        this.tripService = tripService;
        this.stopWait = stopWait;
    }

    public Trip endForRider(Long tripId, Long riderId) {
        return endAfterLock(tripId, riderId, () -> tripService.endForRider(tripId, riderId));
    }

    public Trip endForRider(Long tripId, Long riderId, DamageReport damage) {
        return endAfterLock(tripId, riderId, () -> tripService.endForRider(tripId, riderId, damage));
    }

    private Trip endAfterLock(Long tripId, Long riderId, Supplier<Trip> end) {
        Trip trip = trips.findById(tripId).orElseThrow(() -> new NotFoundException("Trip not found"));
        if (!riderId.equals(trip.getRiderId())) throw new ForbiddenException("Only the rider can end this trip");
        trip.requireActive();
        if (!trip.isUnlockConfirmed()) {
            throw new ConflictException("Wait for the scooter to confirm the unlock before ending the trip");
        }
        lock(trip.getScooterId());
        try {
            waitUntilLockedAndStopped(trip.getScooterId());
            return end.get();
        } catch (ConflictException exception) {
            throw new ConflictException(exception.getMessage() + "." + LOCKED_RETRY, exception);
        }
    }

    private void lock(Long scooterId) {
        CommandReply reply;
        try {
            reply = commands.send(scooterId, ScooterCommand.LOCK).join();
        } catch (CompletionException exception) {
            throw new ConflictException("The scooter did not confirm the lock");
        }
        if (reply.rejected()) throw new ConflictException("The scooter refused the lock: " + reply.reason());
    }

    private void waitUntilLockedAndStopped(Long scooterId) {
        long deadline = System.nanoTime() + stopWait.toNanos();
        while (!isLockedAndStopped(scooterId)) {
            if (System.nanoTime() >= deadline) {
                throw new ConflictException("Wait for locked, stationary telemetry before ending the trip");
            }
            try {
                Thread.sleep(POLL);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new ConflictException("Wait for locked, stationary telemetry before ending the trip");
            }
        }
    }

    private boolean isLockedAndStopped(Long scooterId) {
        return states.findById(scooterId)
                .map(state -> state.isLocked() && state.getPositionStatus() != PositionStatus.MOVING)
                .orElse(true);
    }
}

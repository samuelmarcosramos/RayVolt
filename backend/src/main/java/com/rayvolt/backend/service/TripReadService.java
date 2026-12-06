package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;

@Service
public class TripReadService {
    private final TripRepository trips;
    private final TripRiderRepository riders;
    private final ScooterStateRepository states;

    public TripReadService(TripRepository trips, TripRiderRepository riders, ScooterStateRepository states) {
        this.trips = trips;
        this.riders = riders;
        this.states = states;
    }

    @Transactional(readOnly = true)
    public Trip get(Long id, Long riderId) {
        Trip trip = trips.findById(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        if (!riderId.equals(trip.getRiderId())) throw new ForbiddenException("Only the rider can read this trip");
        return trip;
    }

    @Transactional
    public Optional<Trip> current(Long riderId) {
        riders.findByIdForUpdate(riderId).orElseThrow(() -> new ForbiddenException("Rider account not found"));
        Optional<Trip> current = trips.findByRiderIdAndEndedAtIsNullAndCancelledAtIsNull(riderId);
        current.ifPresent(trip -> {
            ScooterState state = states.findById(trip.getScooterId()).orElse(null);
            if (!trip.isUnlockConfirmed() && state != null && !state.isLocked()
                    && !state.getReadingAt().isBefore(trip.getStartedAt())) {
                trip.confirmUnlock();
                trips.save(trip);
            }
        });
        return current;
    }
}

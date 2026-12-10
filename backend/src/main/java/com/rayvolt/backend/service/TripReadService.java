package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import com.rayvolt.backend.errors.BadRequestException;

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

    @Schema(description = "One page of the rider's ended trips, newest first; hasNext tells if an older page exists",
            example = """
            {"trips": [{"id": 57, "riderId": 4, "scooterId": 12, "startedAt": "2026-12-10T10:00:00Z", "startHubId": 1, "endedAt": "2026-12-10T10:41:00Z", "unlockConfirmed": true, "endHubId": 2, "endLat": 40.6302, "endLon": -8.6571, "kmRidden": 3.4, "overtimeMinutes": 6, "overtimeCharge": 1.50, "noHubCharge": 0.00, "totalCharge": 1.50}], "hasNext": false}""")
    public record History(List<Trip> trips, boolean hasNext) { }

    @Transactional(readOnly = true)
    public History history(Long riderId, int page) {
        if (page < 0) throw new BadRequestException("Page must be zero or greater");
        var result = trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(
                riderId, PageRequest.of(page, 20));
        return new History(result.getContent(), result.hasNext());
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

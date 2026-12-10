package com.rayvolt.backend.service;

import com.rayvolt.backend.dto.TripChargeDto;
import com.rayvolt.backend.dto.TripHistoryResponse;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Optional;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import com.rayvolt.backend.errors.BadRequestException;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class TripReadService {
    private final TripRepository trips;
    private final TripRiderRepository riders;
    private final ScooterStateRepository states;
    private final HubRepository hubs;

    public TripReadService(TripRepository trips, TripRiderRepository riders, ScooterStateRepository states, HubRepository hubs) {
        this.trips = trips;
        this.riders = riders;
        this.states = states;
        this.hubs = hubs;
    }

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

    @Transactional(readOnly = true)
    public List<TripHistoryResponse> history(Long riderId) {
        List<Trip> riderTrips = trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(riderId);
        if (riderTrips.isEmpty()) {
            return List.of();
        }
        Set<Long> hubIds = new HashSet<>();
        for (Trip trip : riderTrips) {
            if (trip.getStartHubId() != null) hubIds.add(trip.getStartHubId());
            if (trip.getEndHubId() != null) hubIds.add(trip.getEndHubId());
        }
        Map<Long, String> hubNames = hubs == null || hubIds.isEmpty()
                ? Map.of()
                : hubs.findAllById(hubIds).stream()
                        .collect(Collectors.toMap(Hub::getId, Hub::getName));

        return riderTrips.stream()
                .map(trip -> toHistoryResponse(trip, hubNames))
                .toList();
    }

    private TripHistoryResponse toHistoryResponse(Trip trip, Map<Long, String> hubNames) {
        List<TripChargeDto> charges = new ArrayList<>();
        BigDecimal totalCharged = BigDecimal.ZERO;

        BigDecimal overtime = trip.getOvertimeCharge();
        if (overtime != null && overtime.signum() > 0) {
            String detail = trip.getOvertimeMinutes() > 0 ? trip.getOvertimeMinutes() + " min overtime" : null;
            charges.add(new TripChargeDto("overtime", overtime, detail));
            totalCharged = totalCharged.add(overtime);
        }

        BigDecimal noHub = trip.getNoHubCharge();
        if (noHub != null && noHub.signum() > 0) {
            charges.add(new TripChargeDto("no hub", noHub, "Ended outside hub"));
            totalCharged = totalCharged.add(noHub);
        }

        long durationMinutes = Math.max(0L, Duration.between(trip.getStartedAt(), trip.getEndedAt()).toMinutes());
        double kmRidden = trip.getKmRidden() != null ? trip.getKmRidden() : 0.0;
        String startHubName = hubNames.getOrDefault(trip.getStartHubId(), "Hub #" + trip.getStartHubId());
        String endHubName = trip.getEndHubId() == null
                ? "Outside hub"
                : hubNames.getOrDefault(trip.getEndHubId(), "Hub #" + trip.getEndHubId());

        return new TripHistoryResponse(
                trip.getId(),
                trip.getScooterId(),
                trip.getStartedAt(),
                trip.getEndedAt(),
                trip.getStartHubId(),
                startHubName,
                trip.getEndHubId(),
                endHubName,
                durationMinutes,
                kmRidden,
                totalCharged,
                List.copyOf(charges)
        );
    }
}

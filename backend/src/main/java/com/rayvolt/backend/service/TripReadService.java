package com.rayvolt.backend.service;

import com.rayvolt.backend.dto.TripChargeDto;
import com.rayvolt.backend.dto.TripHistoryResponse;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.ScooterState;
import com.rayvolt.backend.model.SpeedingCharge;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TripReadService {
    private static final int HISTORY_PAGE_SIZE = 20;

    private final TripRepository trips;
    private final TripRiderRepository riders;
    private final ScooterStateRepository states;
    private final HubRepository hubs;
    private final MaintenanceTicketRepository tickets;

    public TripReadService(TripRepository trips, TripRiderRepository riders, ScooterStateRepository states,
            HubRepository hubs, MaintenanceTicketRepository tickets) {
        this.trips = trips;
        this.riders = riders;
        this.states = states;
        this.hubs = hubs;
        this.tickets = tickets;
    }

    @Schema(description = "One page of the rider's ended trips, newest first, with itemized charges; hasNext tells if an "
            + "older page exists. damageStatus is PENDING, CONFIRMED or REJECTED when damage was reported, else null",
            example = """
            {"trips": [{"id": 57, "scooterId": 12, "startedAt": "2026-12-10T10:00:00Z", "endedAt": "2026-12-10T10:41:00Z", "startHubId": 1, "startHubName": "Main Gate", "endHubId": 2, "endHubName": "Assembly", "durationMinutes": 41, "kmRidden": 3.4, "totalCharged": 5.00, "damageStatus": null, "charges": [{"reason": "overtime", "amount": 3.00, "detail": "6 min overtime"}, {"reason": "speeding", "amount": 2.00, "detail": "Yard, 22 km/h (limit 15 km/h)"}], "speedingCharges": [{"zoneId": 3, "zoneName": "Yard", "speedKmh": 22.0, "limitKmh": 15, "amount": 2.00, "recordedAt": "2026-12-10T10:20:00Z"}]}], "hasNext": false}""")
    public record History(List<TripHistoryResponse> trips, boolean hasNext) { }

    @Transactional(readOnly = true)
    public History history(Long riderId, int page) {
        if (page < 0) {
            throw new BadRequestException("Page must be zero or greater");
        }
        Slice<Trip> result = trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(
                riderId, PageRequest.of(page, HISTORY_PAGE_SIZE));
        List<Trip> pageTrips = result.getContent();
        Map<Long, String> hubNames = hubNamesFor(pageTrips);
        Map<Long, String> damageStatuses = damageStatusesFor(pageTrips);
        List<TripHistoryResponse> history = pageTrips.stream()
                .map(trip -> toHistoryResponse(trip, hubNames, damageStatuses))
                .toList();
        return new History(history, result.hasNext());
    }

    private Map<Long, String> hubNamesFor(List<Trip> pageTrips) {
        Set<Long> hubIds = new HashSet<>();
        for (Trip trip : pageTrips) {
            if (trip.getStartHubId() != null) {
                hubIds.add(trip.getStartHubId());
            }
            if (trip.getEndHubId() != null) {
                hubIds.add(trip.getEndHubId());
            }
        }
        return hubIds.isEmpty()
                ? Map.of()
                : hubs.findAllById(hubIds).stream()
                        .collect(Collectors.toMap(Hub::getId, Hub::getName));
    }

    private Map<Long, String> damageStatusesFor(List<Trip> pageTrips) {
        List<Long> tripIds = pageTrips.stream()
                .map(Trip::getId)
                .filter(id -> id != null)
                .toList();
        if (tripIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new HashMap<>();
        for (Object[] row : tickets.findDamageStatusesByTripIds(tripIds)) {
            if (row[0] != null && row[1] != null) {
                result.put((Long) row[0], row[1].toString());
            }
        }
        return result;
    }

    private TripHistoryResponse toHistoryResponse(Trip trip, Map<Long, String> hubNames,
            Map<Long, String> damageStatuses) {
        List<TripChargeDto> charges = new ArrayList<>();

        BigDecimal overtime = trip.getOvertimeCharge();
        if (overtime != null && overtime.signum() > 0) {
            String detail = trip.getOvertimeMinutes() > 0 ? trip.getOvertimeMinutes() + " min overtime" : null;
            charges.add(new TripChargeDto("overtime", overtime, detail));
        }

        BigDecimal noHub = trip.getNoHubCharge();
        if (noHub != null && noHub.signum() > 0) {
            charges.add(new TripChargeDto("no hub", noHub, "Ended outside hub"));
        }

        for (SpeedingCharge speeding : trip.getSpeedingCharges()) {
            String speed = BigDecimal.valueOf(speeding.getSpeedKmh()).stripTrailingZeros().toPlainString();
            charges.add(new TripChargeDto("speeding", speeding.getAmount(), speeding.getZoneName() + ", "
                    + speed + " km/h (limit " + speeding.getLimitKmh() + " km/h)"));
        }

        BigDecimal damage = trip.getDamageCharge();
        if (damage != null && damage.signum() > 0) {
            charges.add(new TripChargeDto("damage", damage, "Confirmed damage fee"));
        }

        String damageStatus = damageStatuses.getOrDefault(
                trip.getId(),
                damage != null && damage.signum() > 0 ? "CONFIRMED" : "NONE"
        );

        long durationMinutes = Math.max(0L, Duration.between(trip.getStartedAt(), trip.getEndedAt()).toMinutes());
        double kmRidden = trip.getKmRidden() == null ? 0.0 : trip.getKmRidden();
        String startHubName = hubName(trip.getStartHubId(), hubNames);
        String endHubName = trip.getEndHubId() == null
                ? "Outside hub"
                : hubName(trip.getEndHubId(), hubNames);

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
                trip.getTotalCharge(),
                damageStatus,
                List.copyOf(charges), trip.getSpeedingCharges());
    }

    private String hubName(Long hubId, Map<Long, String> hubNames) {
        if (hubId == null) {
            return "Unknown hub";
        }
        return hubNames.getOrDefault(hubId, "Hub #" + hubId);
    }

    @Transactional(readOnly = true)
    public Trip get(Long id, Long riderId) {
        Trip trip = trips.findById(id).orElseThrow(() -> new NotFoundException("Trip not found"));
        if (!riderId.equals(trip.getRiderId())) {
            throw new ForbiddenException("Only the rider can read this trip");
        }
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

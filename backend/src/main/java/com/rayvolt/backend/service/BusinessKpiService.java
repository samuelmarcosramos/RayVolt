package com.rayvolt.backend.service;

import com.rayvolt.backend.dto.BusinessKpisResponse;
import com.rayvolt.backend.dto.BusinessKpisResponse.DailyTripCount;
import com.rayvolt.backend.dto.BusinessKpisResponse.FleetUsageKpi;
import com.rayvolt.backend.dto.BusinessKpisResponse.HubTripCount;
import com.rayvolt.backend.dto.BusinessKpisResponse.PenaltyKpi;
import com.rayvolt.backend.dto.BusinessKpisResponse.SlaKpi;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.KpiPeriod;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.TripRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BusinessKpiService {
    private final TripRepository trips;
    private final HubRepository hubs;
    private final ScooterRepository scooters;
    private final MaintenanceTicketRepository tickets;
    private final Clock clock;

    public BusinessKpiService(TripRepository trips, HubRepository hubs, ScooterRepository scooters,
            MaintenanceTicketRepository tickets, Clock clock) {
        this.trips = trips;
        this.hubs = hubs;
        this.scooters = scooters;
        this.tickets = tickets;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BusinessKpisResponse summarize(KpiPeriod period) {
        Instant now = clock.instant();
        Instant from = period.startFrom(now);

        List<Trip> completedTrips = trips.findByEndedAtIsNotNullAndEndedAtGreaterThanEqual(from);
        List<DailyTripCount> perDay = buildTripsPerDay(completedTrips, period, now);
        List<HubTripCount> perHub = buildTripsPerHub(completedTrips);
        FleetUsageKpi fleetUsage = buildFleetUsage();
        List<PenaltyKpi> penalties = buildPenalties(completedTrips);
        SlaKpi sla = buildSla(from);

        return new BusinessKpisResponse(
                period,
                completedTrips.size(),
                perDay,
                perHub,
                fleetUsage,
                penalties,
                sla
        );
    }

    private List<DailyTripCount> buildTripsPerDay(List<Trip> completedTrips, KpiPeriod period, Instant now) {
        Map<LocalDate, Long> countsByDay = completedTrips.stream()
                .collect(Collectors.groupingBy(
                        trip -> trip.getEndedAt().atZone(ZoneOffset.UTC).toLocalDate(),
                        Collectors.counting()));

        LocalDate cursor = period.firstDate(now);
        LocalDate end = period.lastDate(now);
        List<DailyTripCount> result = new ArrayList<>();
        while (!cursor.isAfter(end)) {
            result.add(new DailyTripCount(cursor, countsByDay.getOrDefault(cursor, 0L)));
            cursor = cursor.plusDays(1);
        }
        return result;
    }

    private List<HubTripCount> buildTripsPerHub(List<Trip> completedTrips) {
        List<Hub> allHubs = hubs.findAll();
        Map<Long, String> hubNames = new HashMap<>(allHubs.size());
        Map<Long, Long> countsByHub = new HashMap<>(allHubs.size());
        for (Hub hub : allHubs) {
            hubNames.put(hub.getId(), hub.getName());
            countsByHub.put(hub.getId(), 0L);
        }
        for (Trip trip : completedTrips) {
            if (trip.getStartHubId() != null) {
                countsByHub.merge(trip.getStartHubId(), 1L, Long::sum);
            }
        }
        return countsByHub.entrySet().stream()
                .map(entry -> new HubTripCount(
                        entry.getKey(),
                        hubNames.getOrDefault(entry.getKey(), "Hub #" + entry.getKey()),
                        entry.getValue()))
                .sorted(Comparator.comparingLong(HubTripCount::count).reversed()
                        .thenComparing(HubTripCount::hubName))
                .toList();
    }

    private FleetUsageKpi buildFleetUsage() {
        long inUse = scooters.countByStatus(ScooterStatus.IN_USE);
        long active = scooters.countByStatusNot(ScooterStatus.RETIRED);
        double share = active == 0 ? 0.0 : (double) inUse / active;
        return new FleetUsageKpi(inUse, active, share);
    }

    private List<PenaltyKpi> buildPenalties(List<Trip> completedTrips) {
        long overtimeCount = 0;
        BigDecimal overtimeTotal = BigDecimal.ZERO;
        long noHubCount = 0;
        BigDecimal noHubTotal = BigDecimal.ZERO;
        long damageCount = 0;
        BigDecimal damageTotal = BigDecimal.ZERO;
        long speedingCount = 0;
        BigDecimal speedingTotal = BigDecimal.ZERO;

        for (Trip trip : completedTrips) {
            if (trip.getOvertimeCharge() != null && trip.getOvertimeCharge().signum() > 0) {
                overtimeCount++;
                overtimeTotal = overtimeTotal.add(trip.getOvertimeCharge());
            }
            if (trip.getNoHubCharge() != null && trip.getNoHubCharge().signum() > 0) {
                noHubCount++;
                noHubTotal = noHubTotal.add(trip.getNoHubCharge());
            }
            if (trip.getDamageCharge() != null && trip.getDamageCharge().signum() > 0) {
                damageCount++;
                damageTotal = damageTotal.add(trip.getDamageCharge());
            }
            speedingCount += trip.getSpeedingCharges().size();
            speedingTotal = speedingTotal.add(trip.getSpeedingCharge());
        }

        return List.of(
                new PenaltyKpi("OVERTIME", overtimeCount, overtimeTotal),
                new PenaltyKpi("NO_HUB", noHubCount, noHubTotal),
                new PenaltyKpi("DAMAGE", damageCount, damageTotal),
                new PenaltyKpi("SPEEDING", speedingCount, speedingTotal)
        );
    }

    private SlaKpi buildSla(Instant from) {
        List<MaintenanceTicket> closedTickets =
                tickets.findByStatusAndClosedAtGreaterThanEqual(MaintenanceTicketStatus.CLOSED, from);
        long closedCount = closedTickets.size();
        long onTimeCount = closedTickets.stream().filter(ticket -> !ticket.isClosedLate()).count();
        Double complianceRate = closedCount == 0 ? null : (double) onTimeCount / closedCount;
        return new SlaKpi(onTimeCount, closedCount, complianceRate);
    }
}
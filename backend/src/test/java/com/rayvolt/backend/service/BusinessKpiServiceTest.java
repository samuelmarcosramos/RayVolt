package com.rayvolt.backend.service;

import com.rayvolt.backend.dto.BusinessKpisResponse;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.KpiPeriod;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.model.ScooterState;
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
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("PT-53")
class BusinessKpiServiceTest {
    private final TripRepository trips = mock(TripRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final MaintenanceTicketRepository tickets = mock(MaintenanceTicketRepository.class);
    private final Instant now = Instant.parse("2026-12-11T15:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final BusinessKpiService service = new BusinessKpiService(trips, hubs, scooters, tickets, clock);

    @Test
    void summarizesTripsPerDayAndHubFleetUsagePenaltiesAndSla() {
        Instant from = KpiPeriod.LAST_7_DAYS.startFrom(now);

        Trip tripWithPenalties = endedTrip(1L, Instant.parse("2026-12-11T10:00:00Z"),
                Instant.parse("2026-12-11T10:25:00Z"), null, 15, new BigDecimal("0.50"));
        Trip cleanTrip = endedTrip(2L, Instant.parse("2026-12-10T09:00:00Z"),
                Instant.parse("2026-12-10T09:10:00Z"), 2L, 30, new BigDecimal("0.50"));

        when(trips.findByEndedAtIsNotNullAndEndedAtGreaterThanEqual(from))
                .thenReturn(List.of(tripWithPenalties, cleanTrip));
        when(hubs.findAll()).thenReturn(List.of(
                new Hub(1L, "Main Gate", 10, 40.64, -8.66),
                new Hub(2L, "Assembly Hall", 10, 40.65, -8.67)
        ));
        when(scooters.countByStatus(ScooterStatus.IN_USE)).thenReturn(3L);
        when(scooters.countByStatusNot(ScooterStatus.RETIRED)).thenReturn(12L);

        MaintenanceTicket onTime = closedTicket(Instant.parse("2026-12-11T08:00:00Z"),
                Instant.parse("2026-12-11T09:00:00Z"));
        MaintenanceTicket late = closedTicket(Instant.parse("2026-12-10T08:00:00Z"),
                Instant.parse("2026-12-11T12:00:00Z"));
        when(tickets.findByStatusAndClosedAtGreaterThanEqual(MaintenanceTicketStatus.CLOSED, from))
                .thenReturn(List.of(onTime, late));

        BusinessKpisResponse result = service.summarize(KpiPeriod.LAST_7_DAYS);

        assertThat(result.period()).isEqualTo(KpiPeriod.LAST_7_DAYS);
        assertThat(result.totalTrips()).isEqualTo(2);
        assertThat(result.tripsPerDay()).hasSize(7);
        assertThat(result.tripsPerDay()).contains(
                new BusinessKpisResponse.DailyTripCount(LocalDate.of(2026, 12, 10), 1),
                new BusinessKpisResponse.DailyTripCount(LocalDate.of(2026, 12, 11), 1)
        );
        assertThat(result.tripsPerHub()).extracting(BusinessKpisResponse.HubTripCount::hubName)
                .containsExactly("Assembly Hall", "Main Gate");
        assertThat(result.fleetUsage().inUseCount()).isEqualTo(3L);
        assertThat(result.fleetUsage().activeFleetCount()).isEqualTo(12L);
        assertThat(result.fleetUsage().usageShare()).isCloseTo(0.25, offset(0.0001));
        assertThat(result.penalties()).containsExactly(
                new BusinessKpisResponse.PenaltyKpi("OVERTIME", 1L, new BigDecimal("2.50")),
                new BusinessKpisResponse.PenaltyKpi("NO_HUB", 1L, new BigDecimal("5.00")),
                new BusinessKpisResponse.PenaltyKpi("DAMAGE", 0L, BigDecimal.ZERO)
        );
        assertThat(result.sla().onTimeCount()).isEqualTo(1L);
        assertThat(result.sla().closedCount()).isEqualTo(2L);
        assertThat(result.sla().complianceRate()).isCloseTo(0.50, offset(0.0001));
    }

    @Test
    void handlesEmptyFleetAndZeroClosedTicketsSafely() {
        Instant from = KpiPeriod.TODAY.startFrom(now);
        when(trips.findByEndedAtIsNotNullAndEndedAtGreaterThanEqual(from)).thenReturn(List.of());
        when(hubs.findAll()).thenReturn(List.of());
        when(scooters.countByStatus(ScooterStatus.IN_USE)).thenReturn(0L);
        when(scooters.countByStatusNot(ScooterStatus.RETIRED)).thenReturn(0L);
        when(tickets.findByStatusAndClosedAtGreaterThanEqual(MaintenanceTicketStatus.CLOSED, from))
                .thenReturn(List.of());

        BusinessKpisResponse result = service.summarize(KpiPeriod.TODAY);

        assertThat(result.tripsPerDay()).hasSize(1);
        assertThat(result.fleetUsage().usageShare()).isZero();
        assertThat(result.sla().complianceRate()).isNull();
    }

    private Trip endedTrip(Long startHubId, Instant startedAt, Instant endedAt, Long endHubId,
            int maxMinutes, BigDecimal overtimeRate) {
        Trip trip = new Trip(1L, 5L, startedAt, startHubId, 10.0, maxMinutes, overtimeRate);
        ScooterState endState = mock(ScooterState.class);
        when(endState.getOdometerKm()).thenReturn(12.0);
        when(endState.getLat()).thenReturn(40.64);
        when(endState.getLon()).thenReturn(-8.66);
        trip.end(endedAt, endState, endHubId);
        return trip;
    }

    private MaintenanceTicket closedTicket(Instant createdAt, Instant closedAt) {
        MaintenanceTicket ticket = new MaintenanceTicket(1L, 5L, MaintenanceTicketType.values()[0],
                "Check brakes", MaintenanceTicketPriority.HIGH, createdAt);
        ticket.startWork();
        ticket.close("Done", closedAt);
        return ticket;
    }
}
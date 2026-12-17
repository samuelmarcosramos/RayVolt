package com.rayvolt.backend.service;

import com.rayvolt.backend.dto.TripChargeDto;
import com.rayvolt.backend.dto.TripHistoryResponse;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.ScooterState;
import com.rayvolt.backend.model.SpeedZone;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

@Tag("PT-19")
class TripHistoryServiceTest {
    private final TripRepository trips = mock(TripRepository.class);
    private final TripRiderRepository riders = mock(TripRiderRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final MaintenanceTicketRepository tickets = mock(MaintenanceTicketRepository.class);
    private final TripReadService service = new TripReadService(trips, riders, states, hubs, tickets);
    private final Instant now = Instant.parse("2026-12-10T10:00:00Z");

    @Test
    @Tag("PT-57")
    void historyIsPagedScopedAndIncludesHubDistanceDurationAndItemizedCharges() {
        Trip trip = new Trip(1L, 7L, now, 2L, 50.0, 10, new BigDecimal("0.50"));
        ReflectionTestUtils.setField(trip, "id", 42L);
        ScooterState endState = mock(ScooterState.class);
        when(endState.getOdometerKm()).thenReturn(54.2);
        when(endState.getLat()).thenReturn(40.64);
        when(endState.getLon()).thenReturn(-8.66);
        trip.chargeSpeeding(new SpeedZone(2L, "Production yard", 40.6043, -8.7202, 120, 10), 18.4, now.plusSeconds(60));
        trip.end(now.plusSeconds(17 * 60), endState, null);
        ReflectionTestUtils.setField(trip, "damageCharge", new BigDecimal("10.00"));

        PageRequest pageRequest = PageRequest.of(0, 20);
        when(trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(1L, pageRequest))
                .thenReturn(new SliceImpl<>(List.of(trip), pageRequest, true));
        when(hubs.findAllById(any())).thenReturn(List.of(new Hub(2L, "Assembly Hall", 10, 40.64, -8.66)));
        when(tickets.findDamageStatusesByTripIds(List.of(42L)))
                .thenReturn(List.<Object[]>of(new Object[]{42L, "CONFIRMED"}));
                
        TripReadService.History history = service.history(1L, 0);

        assertThat(history.hasNext()).isTrue();
        assertThat(history.trips()).hasSize(1);
        TripHistoryResponse item = history.trips().getFirst();
        assertThat(item.startHubName()).isEqualTo("Assembly Hall");
        assertThat(item.endHubName()).isEqualTo("Outside hub");
        assertThat(item.durationMinutes()).isEqualTo(17L);
        assertThat(item.kmRidden()).isCloseTo(4.2, org.assertj.core.data.Offset.offset(0.001));
        assertThat(item.damageStatus()).isEqualTo("CONFIRMED");
        assertThat(item.totalCharged()).isEqualByComparingTo("18.00");
        assertThat(item.charges()).containsExactly(
                new TripChargeDto("overtime", new BigDecimal("1.00"), "2 min overtime"),
                new TripChargeDto("no hub", new BigDecimal("5.00"), "Ended outside hub"),
                new TripChargeDto("speeding", new BigDecimal("2.00"), "Production yard, 18.4 km/h (limit 10 km/h)"),
                new TripChargeDto("damage", new BigDecimal("10.00"), "Confirmed damage fee"));
        assertThatThrownBy(() -> service.history(1L, -1))
                .isInstanceOf(com.rayvolt.backend.errors.BadRequestException.class);
        verify(trips).findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(1L, pageRequest);
    }

    @Test
    void returnsEmptyPageWhenRiderHasNoCompletedTrips() {
        PageRequest pageRequest = PageRequest.of(0, 20);
        when(trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(99L, pageRequest))
                .thenReturn(new SliceImpl<>(List.of(), pageRequest, false));
        assertThat(service.history(99L, 0)).isEqualTo(new TripReadService.History(List.of(), false));
    }
}

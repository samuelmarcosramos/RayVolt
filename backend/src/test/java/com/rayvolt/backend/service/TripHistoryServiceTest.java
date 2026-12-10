package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-57")
class TripHistoryServiceTest {
    private final TripRepository trips = mock(TripRepository.class);
    private final TripRiderRepository riders = mock(TripRiderRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final TripReadService service = new TripReadService(trips, riders, states);
    private final Instant now = Instant.parse("2026-11-25T10:00:00Z");

    @Test @Tag("PT-57")
    void historyIsBoundedAndScopedToTheAuthenticatedRider() {
        Trip trip = new Trip(1L, 7L, now, 2L, 0, 30, BigDecimal.ONE);
        var pageable = org.springframework.data.domain.PageRequest.of(2, 20);
        when(trips.findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(1L, pageable))
                .thenReturn(new org.springframework.data.domain.SliceImpl<>(java.util.List.of(trip), pageable, true));
        assertThat(service.history(1L, 2)).isEqualTo(new TripReadService.History(java.util.List.of(trip), true));
        assertThatThrownBy(() -> service.history(1L, -1))
                .isInstanceOf(com.rayvolt.backend.errors.BadRequestException.class);
        verify(trips).findByRiderIdAndEndedAtIsNotNullOrderByStartedAtDescIdDesc(1L, pageable);
        verifyNoMoreInteractions(trips);
    }

}

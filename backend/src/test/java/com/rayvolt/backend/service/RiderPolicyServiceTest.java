package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-16")
class RiderPolicyServiceTest {
    @Test
    void returnsThePersistedPolicyForAnActiveRiderOnly() {
        TripRiderRepository riders = mock(TripRiderRepository.class);
        TripPolicyRepository policies = mock(TripPolicyRepository.class);
        RiderPolicyService service = new RiderPolicyService(riders, policies,
                Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC));
        TripPolicy policy = new TripPolicy(RiderCategory.WORKER, LocalTime.MIN, LocalTime.MIN,
                "Europe/Lisbon", 30, Set.of("Standard"));
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        when(policies.findById(RiderCategory.WORKER)).thenReturn(Optional.of(policy));
        assertThat(service.forRider(1L)).as("Category policy contains only category restrictions").isSameAs(policy);
        assertThat(service.forRider(1L).getMaxMinutes()).as("Category duration remains unchanged").isEqualTo(30);
        assertThatThrownBy(() -> service.forRider(2L)).isInstanceOf(ForbiddenException.class);
    }
}

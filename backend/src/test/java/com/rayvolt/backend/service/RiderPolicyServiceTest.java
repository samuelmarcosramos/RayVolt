package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-16")
class RiderPolicyServiceTest {
    @Test
    void returnsThePersistedPolicyForAnActiveRiderOnly() {
        TripRiderRepository riders = mock(TripRiderRepository.class);
        TripPolicyRepository policies = mock(TripPolicyRepository.class);
        TripRulesService rules = mock(TripRulesService.class);
        when(rules.current()).thenReturn(com.rayvolt.backend.RulesFixture.defaults());
        RiderPolicyService service = new RiderPolicyService(riders, policies,
                Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC), rules);
        TripPolicy policy = new TripPolicy(RiderCategory.WORKER, LocalTime.MIN, LocalTime.MIN,
                "Europe/Lisbon", 20, 30, BigDecimal.ONE, Set.of("Standard"));
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        when(policies.findById(RiderCategory.WORKER)).thenReturn(Optional.of(policy));
        assertThat(service.forRider(1L).getMinimumBattery()).as("Global rules override the category battery threshold").isEqualTo(10);
        assertThat(service.forRider(1L).getMaxMinutes()).as("Category duration remains unchanged").isEqualTo(30);
        assertThatThrownBy(() -> service.forRider(2L)).isInstanceOf(ForbiddenException.class);
    }
}

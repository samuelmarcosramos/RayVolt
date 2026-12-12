package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.repository.TripPolicyRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-49")
class CategoryRulesServiceTest {
    private final TripPolicyRepository policies = mock(TripPolicyRepository.class);
    private final CategoryRulesService service = new CategoryRulesService(policies);

    private static TripPolicy policy(RiderCategory category, int maxMinutes) {
        return new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", maxMinutes,
                Set.of("Standard"));
    }

    private static CategoryRules allDay(RiderCategory category, int maxMinutes) {
        return new CategoryRules(category, maxMinutes, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                List.of("standard"));
    }

    @Test
    void listsEveryCategoryInRoleOrder() {
        when(policies.findAll()).thenReturn(List.of(policy(RiderCategory.VISITOR, 20), policy(RiderCategory.WORKER, 30)));
        assertThat(service.list()).containsExactly(allDay(RiderCategory.WORKER, 30),
                allDay(RiderCategory.VISITOR, 20));
    }

    @Test
    void changingTheMaxTripTimeSavesItForThatCategory() {
        TripPolicy visitor = policy(RiderCategory.VISITOR, 30);
        when(policies.findById(RiderCategory.VISITOR)).thenReturn(Optional.of(visitor));
        when(policies.save(visitor)).thenReturn(visitor);
        assertThat(service.changeMaxMinutes(RiderCategory.VISITOR, 45))
                .isEqualTo(allDay(RiderCategory.VISITOR, 45));
        verify(policies).save(visitor);
    }

    @Test
    void anInvalidMaxTripTimeIsNotSaved() {
        when(policies.findById(RiderCategory.VISITOR)).thenReturn(Optional.of(policy(RiderCategory.VISITOR, 30)));
        assertThatThrownBy(() -> service.changeMaxMinutes(RiderCategory.VISITOR, 0))
                .isInstanceOf(BadRequestException.class);
        verify(policies, never()).save(any());
    }

    @Test
    void aCategoryWithoutPolicyIsNotFound() {
        when(policies.findById(RiderCategory.WORKER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changeMaxMinutes(RiderCategory.WORKER, 45))
                .isInstanceOf(NotFoundException.class).hasMessage("No trip policy configured for this rider category");
    }
}

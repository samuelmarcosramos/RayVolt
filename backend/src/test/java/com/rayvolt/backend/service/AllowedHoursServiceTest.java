package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.repository.TripPolicyRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** PT-50: saving the allowed hours of a rider role. */
@Tag("PT-50")
class AllowedHoursServiceTest {
    private final TripPolicyRepository policies = mock(TripPolicyRepository.class);
    private final CategoryRulesService service = new CategoryRulesService(policies);

    private static TripPolicy policy(RiderCategory category, int maxMinutes) {
        return new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", maxMinutes,
                Set.of("Standard"));
    }

    @Test
    void changingTheHoursSavesThemForThatCategoryOnly() {
        TripPolicy worker = policy(RiderCategory.WORKER, 30);
        when(policies.findById(RiderCategory.WORKER)).thenReturn(Optional.of(worker));
        when(policies.save(worker)).thenReturn(worker);
        CategoryRules saved = service.changeHours(RiderCategory.WORKER, LocalTime.of(8, 0), LocalTime.of(18, 0));
        assertThat(saved).isEqualTo(new CategoryRules(RiderCategory.WORKER, 30, LocalTime.of(8, 0),
                LocalTime.of(18, 0), "Europe/Lisbon", List.of("standard")));
        verify(policies).save(worker);
    }

    @Test
    void missingHoursAreNotSaved() {
        when(policies.findById(RiderCategory.WORKER)).thenReturn(Optional.of(policy(RiderCategory.WORKER, 30)));
        assertThatThrownBy(() -> service.changeHours(RiderCategory.WORKER, LocalTime.of(8, 0), null))
                .isInstanceOf(BadRequestException.class).hasMessage("Start and end hour are required");
        verify(policies, never()).save(any());
    }

    @Test
    void hoursOfACategoryWithoutPolicyAreNotFound() {
        when(policies.findById(RiderCategory.VISITOR)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changeHours(RiderCategory.VISITOR, LocalTime.of(8, 0), LocalTime.of(18, 0)))
                .isInstanceOf(NotFoundException.class);
    }
}

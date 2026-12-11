package com.rayvolt.backend.service;

import com.rayvolt.backend.RulesFixture;
import com.rayvolt.backend.model.TripRules;
import com.rayvolt.backend.repository.TripRulesRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-52")
class TripRulesServiceTest {
    @Test void savesNewRevisionWithServerTimeAndAuthorWithoutEditingHistory() {
        TripRulesRepository repository = mock(TripRulesRepository.class);
        Instant now = Instant.parse("2026-12-08T12:00:00Z");
        TripRulesService service = new TripRulesService(repository, Clock.fixed(now, ZoneOffset.UTC));
        var previous = RulesFixture.defaults();
        when(repository.save(any())).thenAnswer(call -> call.getArgument(0));
        var saved = service.update(previous.getValues(), "synthetic-manager-2");
        assertThat(saved.getChangedBy()).isEqualTo("synthetic-manager-2");
        assertThat(saved.getChangedAt()).isEqualTo(now);
        assertThat(previous.getChangedBy()).as("Previous revision is unchanged").isEqualTo("synthetic-manager");
        when(repository.findFirstByOrderByIdDesc()).thenReturn(Optional.of(saved));
        when(repository.findAllByOrderByIdDesc()).thenReturn(List.of(saved, previous));
        assertThat(service.current()).isSameAs(saved);
        assertThat(service.history()).containsExactly(saved, previous);
        verify(repository, never()).delete(any(TripRules.class));
    }
}

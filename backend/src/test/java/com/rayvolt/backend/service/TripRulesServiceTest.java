package com.rayvolt.backend.service;

import com.rayvolt.backend.RulesFixture;
import com.rayvolt.backend.model.TripRules;
import com.rayvolt.backend.repository.TripRulesRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.model.Role;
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
        TripRulesService service = new TripRulesService(repository, Clock.fixed(now, ZoneOffset.UTC), mock(UserAccountRepository.class));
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
    @Test void resolvesNumericAuthorsInOneBatchWithoutChangingTheStoredAudit() {
        var repository = mock(TripRulesRepository.class);
        var users = mock(UserAccountRepository.class);
        var service = new TripRulesService(repository, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), users);
        var manager = new UserAccount("Demo manager", "manager@valdren.example", "no-login", Role.CLIENT_MANAGER, null);
        org.springframework.test.util.ReflectionTestUtils.setField(manager, "id", 42L);
        when(users.findAllById(List.of(42L, 99L))).thenReturn(List.of(manager));
        var revisions = List.of("42", "0042", "99", "system", "Legacy manager").stream()
                .map(author -> new TripRules(RulesFixture.defaults().getValues(), author, Instant.EPOCH)).toList();

        assertThat(service.authorNames(revisions)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "42", "Demo manager", "0042", "Demo manager", "99", "Unknown account",
                "system", "System", "Legacy manager", "Legacy manager"));
        assertThat(revisions).extracting(TripRules::getChangedBy)
                .containsExactly("42", "0042", "99", "system", "Legacy manager");
        verify(users).findAllById(List.of(42L, 99L));
    }

    @Test void seedAndLegacyAuthorsNeedNoAccountLookup() {
        var users = mock(UserAccountRepository.class);
        var service = new TripRulesService(mock(TripRulesRepository.class), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), users);
        var seed = new TripRules(RulesFixture.defaults().getValues(), "system", Instant.EPOCH);
        assertThat(service.authorNames(List.of(seed))).containsEntry("system", "System");
        verifyNoInteractions(users);
    }

}

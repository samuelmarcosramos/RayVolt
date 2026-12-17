package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.DepositAccountRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** PT-11: end dates of temporary accounts and the rider categories the admin sees. */
@Tag("PT-11")
class TemporaryAccountsServiceTest {
    private static final LocalDate END = LocalDate.parse("2027-01-31");
    private static final LocalDate TODAY = LocalDate.parse("2026-11-25");

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final TripRiderRepository riders = mock(TripRiderRepository.class);
    private final UserService service = new UserService(users, riders, mock(DepositAccountRepository.class), passwords,
            Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC));

    private void databaseAssignsId(long id) {
        when(users.saveAndFlush(any())).thenAnswer(call -> {
            UserAccount user = call.getArgument(0);
            ReflectionTestUtils.setField(user, "id", id);
            return user;
        });
    }

    @Test
    void anEndDateBeforeTodayIsRejectedBeforeSaving() {
        assertThatThrownBy(() -> service.create("Vera", "vera@valdren.example", "Initial-pass", Role.USER,
                TODAY.minusDays(1), RiderCategory.VISITOR))
                .isInstanceOf(BadRequestException.class).hasMessage("The end date cannot be in the past");
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(riders);
    }

    @ParameterizedTest(name = "end date {0} days from today is accepted")
    @CsvSource({"0", "1"})
    void anEndDateFromTodayOnIsAccepted(int days) {
        databaseAssignsId(10);
        UserAccount created = service.create("Vera", "vera@valdren.example", "Initial-pass", Role.USER,
                TODAY.plusDays(days), RiderCategory.VISITOR);
        assertThat(created.getEndDate()).as("Last day of use").isEqualTo(TODAY.plusDays(days));
    }

    @Test
    void anEndDateInThePastIsRejectedForEveryRole() {
        assertThatThrownBy(() -> service.create("Olga", "olga@valdren.example", "Initial-pass", Role.OPERATOR,
                TODAY.minusDays(1), null))
                .isInstanceOf(BadRequestException.class).hasMessage("The end date cannot be in the past");
    }

    @Test
    void riderCategoriesAreReturnedByAccountId() {
        when(riders.findAll()).thenReturn(List.of(new TripRider(7L, RiderCategory.CONTRACTOR, true, END),
                new TripRider(8L, RiderCategory.WORKER, true, null)));
        assertThat(service.riderCategories())
                .isEqualTo(Map.of(7L, RiderCategory.CONTRACTOR, 8L, RiderCategory.WORKER));
    }

    @Test
    void riderCategoryOfAnAccountWithoutRiderIsEmpty() {
        when(riders.findById(7L)).thenReturn(Optional.of(new TripRider(7L, RiderCategory.VISITOR, true, END)));
        assertThat(service.riderCategoryOf(7L)).contains(RiderCategory.VISITOR);
        assertThat(service.riderCategoryOf(9L)).isEmpty();
    }
}

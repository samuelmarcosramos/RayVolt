package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.TripRiderRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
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

@Tag("PT-10")
class UserServiceTest {
    private static final LocalDate END = LocalDate.parse("2027-01-31");
    private static final LocalDate TODAY = LocalDate.parse("2026-11-25");

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final TripRiderRepository riders = mock(TripRiderRepository.class);
    private final UserService service = new UserService(users, riders, passwords,
            Clock.fixed(Instant.parse("2026-11-25T10:00:00Z"), ZoneOffset.UTC));

    private void databaseAssignsId(long id) {
        when(users.saveAndFlush(any())).thenAnswer(call -> {
            UserAccount user = call.getArgument(0);
            ReflectionTestUtils.setField(user, "id", id);
            return user;
        });
    }

    private UserAccount stored(long id, Role role) {
        UserAccount user = new UserAccount("Person " + id, "person" + id + "@valdren.example", "hash", role, null);
        ReflectionTestUtils.setField(user, "id", id);
        when(users.findById(id)).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void createStoresNormalisedEmailHashedPasswordRoleAndEndDate() {
        databaseAssignsId(7);
        UserAccount created = service.create("Rui Contractor", " Rui@Valdren.example ", "Initial-pass", Role.USER, END,
                RiderCategory.CONTRACTOR);
        ArgumentCaptor<UserAccount> saved = ArgumentCaptor.forClass(UserAccount.class);
        verify(users).saveAndFlush(saved.capture());
        assertThat(saved.getValue()).isSameAs(created);
        assertThat(created.getEmail()).isEqualTo("rui@valdren.example");
        assertThat(created.getRole()).isEqualTo(Role.USER);
        assertThat(created.getEndDate()).isEqualTo(END);
        assertThat(created.getPasswordHash()).isNotEqualTo("Initial-pass");
        assertThat(passwords.matches("Initial-pass", created.getPasswordHash())).as("Hash matches").isTrue();
    }

    @Test
    void createdUserGetsTheRiderAccountWithTheSameIdValidUntilTheEndDate() {
        databaseAssignsId(7);
        service.create("Rui Contractor", "rui@valdren.example", "Initial-pass", Role.USER, END, RiderCategory.CONTRACTOR);
        ArgumentCaptor<TripRider> rider = ArgumentCaptor.forClass(TripRider.class);
        verify(riders).save(rider.capture());
        assertThat(rider.getValue().getId()).as("Rider id is the user id").isEqualTo(7L);
        assertThat(rider.getValue().getCategory()).isEqualTo(RiderCategory.CONTRACTOR);
        assertThat(rider.getValue().getValidUntil()).as("Rider valid until the account end date").isEqualTo(END);
    }

    @Test
    void workerAndSecurityGuardNeedNoEndDate() {
        databaseAssignsId(8);
        service.create("Wanda", "wanda@valdren.example", "Initial-pass", Role.USER, null, RiderCategory.WORKER);
        service.create("Sam", "sam@valdren.example", "Initial-pass", Role.USER, null, RiderCategory.SECURITY_GUARD);
        verify(riders, times(2)).save(any());
    }

    @Test
    void contractorAndVisitorWithoutEndDateAreRejectedBeforeSaving() {
        for (RiderCategory category : List.of(RiderCategory.CONTRACTOR, RiderCategory.VISITOR)) {
            assertThatThrownBy(() -> service.create("Vera", "vera@valdren.example", "Initial-pass", Role.USER, null, category))
                    .isInstanceOf(BadRequestException.class).hasMessage("Contractor and visitor accounts need an end date");
        }
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(riders);
    }

    @Test
    void userWithoutRiderCategoryIsRejected() {
        assertThatThrownBy(() -> service.create("Rui", "rui@valdren.example", "Initial-pass", Role.USER, END, null))
                .isInstanceOf(BadRequestException.class).hasMessage("A USER account needs a rider category");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void otherRolesGetNoRiderAccountAndCannotHaveACategory() {
        databaseAssignsId(9);
        service.create("Olga", "olga@valdren.example", "Initial-pass", Role.OPERATOR, null, null);
        verifyNoInteractions(riders);
        assertThatThrownBy(() -> service.create("Olga", "olga2@valdren.example", "Initial-pass", Role.OPERATOR, null,
                RiderCategory.WORKER))
                .isInstanceOf(BadRequestException.class).hasMessage("Only USER accounts have a rider category");
    }

    @Test
    void existingEmailIsRejectedIgnoringCase() {
        when(users.existsByEmail("rui@valdren.example")).thenReturn(true);
        assertThatThrownBy(() -> service.create("Rui", "RUI@valdren.example", "Initial-pass", Role.USER, null,
                RiderCategory.WORKER))
                .isInstanceOf(ConflictException.class).hasMessage("An account with this email already exists");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void concurrentDuplicateCaughtByTheDatabaseIsAlsoAConflict() {
        when(users.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("users_email_key"));
        assertThatThrownBy(() -> service.create("Rui", "rui@valdren.example", "Initial-pass", Role.USER, null,
                RiderCategory.WORKER))
                .isInstanceOf(ConflictException.class).hasMessage("An account with this email already exists");
    }

    @Test
    void changeRoleSavesTheNewRole() {
        UserAccount user = stored(3L, Role.USER);
        when(users.save(user)).thenReturn(user);
        assertThat(service.changeRole(3L, Role.OPERATOR).getRole()).isEqualTo(Role.OPERATOR);
        verify(users).save(user);
    }

    @Test
    void unknownAccountIsNotFound() {
        when(users.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changeRole(99L, Role.USER))
                .isInstanceOf(NotFoundException.class).hasMessage("Account not found");
    }

    @Test
    void theLastAdminCannotLoseTheAdminRole() {
        UserAccount admin = stored(1L, Role.ADMIN);
        when(users.lockAdmins()).thenReturn(List.of(admin));
        assertThatThrownBy(() -> service.changeRole(1L, Role.USER))
                .isInstanceOf(ConflictException.class).hasMessage("At least one admin account must remain");
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        verify(users, never()).save(any());
    }

    @Test
    void anAdminCanBeDemotedWhileAnotherAdminRemains() {
        UserAccount admin = stored(1L, Role.ADMIN);
        UserAccount other = stored(2L, Role.ADMIN);
        when(users.lockAdmins()).thenReturn(List.of(admin, other));
        when(users.save(admin)).thenReturn(admin);
        assertThat(service.changeRole(1L, Role.CLIENT_MANAGER).getRole()).isEqualTo(Role.CLIENT_MANAGER);
    }

    @Test
    void keepingTheLastAdminAsAdminIsAllowed() {
        UserAccount admin = stored(1L, Role.ADMIN);
        when(users.save(admin)).thenReturn(admin);
        assertThat(service.changeRole(1L, Role.ADMIN).getRole()).isEqualTo(Role.ADMIN);
        verify(users, never()).lockAdmins();
    }

    @Test
    void listReturnsAccountsSortedByTheRepository() {
        UserAccount a = stored(1L, Role.ADMIN);
        when(users.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(a));
        assertThat(service.list()).containsExactly(a);
    }

    @Tag("PT-11")
    @Test
    void anEndDateBeforeTodayIsRejectedBeforeSaving() {
        assertThatThrownBy(() -> service.create("Vera", "vera@valdren.example", "Initial-pass", Role.USER,
                TODAY.minusDays(1), RiderCategory.VISITOR))
                .isInstanceOf(BadRequestException.class).hasMessage("The end date cannot be in the past");
        verify(users, never()).saveAndFlush(any());
        verifyNoInteractions(riders);
    }

    @Tag("PT-11")
    @ParameterizedTest(name = "end date {0} days from today is accepted")
    @CsvSource({"0", "1"})
    void anEndDateFromTodayOnIsAccepted(int days) {
        databaseAssignsId(10);
        UserAccount created = service.create("Vera", "vera@valdren.example", "Initial-pass", Role.USER,
                TODAY.plusDays(days), RiderCategory.VISITOR);
        assertThat(created.getEndDate()).as("Last day of use").isEqualTo(TODAY.plusDays(days));
    }

    @Tag("PT-11")
    @Test
    void anEndDateInThePastIsRejectedForEveryRole() {
        assertThatThrownBy(() -> service.create("Olga", "olga@valdren.example", "Initial-pass", Role.OPERATOR,
                TODAY.minusDays(1), null))
                .isInstanceOf(BadRequestException.class).hasMessage("The end date cannot be in the past");
    }

    @Tag("PT-11")
    @Test
    void riderCategoriesAreReturnedByAccountId() {
        when(riders.findAll()).thenReturn(List.of(new TripRider(7L, RiderCategory.CONTRACTOR, true, END),
                new TripRider(8L, RiderCategory.WORKER, true, null)));
        assertThat(service.riderCategories())
                .isEqualTo(Map.of(7L, RiderCategory.CONTRACTOR, 8L, RiderCategory.WORKER));
    }

    @Tag("PT-11")
    @Test
    void riderCategoryOfAnAccountWithoutRiderIsEmpty() {
        when(riders.findById(7L)).thenReturn(Optional.of(new TripRider(7L, RiderCategory.VISITOR, true, END)));
        assertThat(service.riderCategoryOf(7L)).contains(RiderCategory.VISITOR);
        assertThat(service.riderCategoryOf(9L)).isEmpty();
    }
}

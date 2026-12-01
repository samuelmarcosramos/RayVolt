package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-10")
class UserServiceTest {
    private static final LocalDate END = LocalDate.parse("2027-01-31");

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final UserService service = new UserService(users, passwords);

    private UserAccount stored(long id, Role role) {
        UserAccount user = new UserAccount("Person " + id, "person" + id + "@valdren.example", "hash", role, null);
        ReflectionTestUtils.setField(user, "id", id);
        when(users.findById(id)).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void createStoresNormalisedEmailHashedPasswordRoleAndEndDate() {
        when(users.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        UserAccount created = service.create("Rui Contractor", " Rui@Valdren.example ", "Initial-pass", Role.USER, END);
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
    void existingEmailIsRejectedIgnoringCase() {
        when(users.existsByEmail("rui@valdren.example")).thenReturn(true);
        assertThatThrownBy(() -> service.create("Rui", "RUI@valdren.example", "Initial-pass", Role.USER, null))
                .isInstanceOf(ConflictException.class).hasMessage("An account with this email already exists");
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void concurrentDuplicateCaughtByTheDatabaseIsAlsoAConflict() {
        when(users.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("users_email_key"));
        assertThatThrownBy(() -> service.create("Rui", "rui@valdren.example", "Initial-pass", Role.USER, null))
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
}

package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.UnauthorizedException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.*;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-9")
class AuthServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-11-25");
    private static final String EMAIL = "ana@valdren.example";
    private static final String PASSWORD = "correct-horse";

    private final PasswordEncoder passwords = new BCryptPasswordEncoder(4);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final TokenService tokens = mock(TokenService.class);
    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, passwords, tokens, Clock.fixed(NOW, ZoneOffset.UTC));
        when(tokens.issue(any())).thenReturn(new IssuedToken("signed-token", NOW.plus(TokenService.LIFETIME)));
    }

    private UserAccount stored(Role role, LocalDate endDate) {
        UserAccount user = new UserAccount("Ana", EMAIL, passwords.encode(PASSWORD), role, endDate);
        ReflectionTestUtils.setField(user, "id", 5L);
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(users.findById(5L)).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void validCredentialsReturnTokenAndUserWithRole() {
        stored(Role.OPERATOR, null);
        LoginResponse response = service.login(EMAIL, PASSWORD);
        assertThat(response.token()).isEqualTo("signed-token");
        assertThat(response.expiresAt()).isEqualTo(NOW.plus(TokenService.LIFETIME));
        assertThat(response.user()).isEqualTo(new CurrentUser(5L, "Ana", EMAIL, Role.OPERATOR));
    }

    @Test
    void emailIsMatchedIgnoringCaseAndSurroundingSpaces() {
        stored(Role.USER, null);
        assertThat(service.login("  ANA@Valdren.example ", PASSWORD).user().email()).isEqualTo(EMAIL);
    }

    @Test
    void wrongPasswordIsRejectedWithoutIssuingAToken() {
        stored(Role.USER, null);
        assertThatThrownBy(() -> service.login(EMAIL, "wrong"))
                .isInstanceOf(UnauthorizedException.class).hasMessage("Invalid email or password");
        verifyNoInteractions(tokens);
    }

    @Test
    void unknownEmailGetsTheSameMessageAsAWrongPassword() {
        when(users.findByEmail("nobody@valdren.example")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.login("nobody@valdren.example", PASSWORD))
                .isInstanceOf(UnauthorizedException.class).hasMessage("Invalid email or password");
        verifyNoInteractions(tokens);
    }

    @Test
    void accountWhoseEndDatePassedYesterdayCannotLogIn() {
        stored(Role.USER, TODAY.minusDays(1));
        assertThatThrownBy(() -> service.login(EMAIL, PASSWORD))
                .isInstanceOf(UnauthorizedException.class).hasMessage("This account has expired");
        verifyNoInteractions(tokens);
    }

    @Test
    void accountEndingTodayOrLaterCanStillLogIn() {
        stored(Role.USER, TODAY);
        assertThat(service.login(EMAIL, PASSWORD).token()).as("End date today").isEqualTo("signed-token");
        stored(Role.USER, TODAY.plusDays(1));
        assertThat(service.login(EMAIL, PASSWORD).token()).as("End date tomorrow").isEqualTo("signed-token");
    }

    @Test
    void expiredAccountWithWrongPasswordDoesNotRevealThatItExists() {
        stored(Role.USER, TODAY.minusDays(1));
        assertThatThrownBy(() -> service.login(EMAIL, "wrong")).hasMessage("Invalid email or password");
    }

    @Test
    void currentReturnsTheStoredUser() {
        UserAccount user = stored(Role.ADMIN, null);
        assertThat(service.current(5L)).isSameAs(user);
    }

    @Test
    void currentRejectsDeletedOrExpiredAccounts() {
        when(users.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.current(9L)).hasMessage("Login required");
        stored(Role.USER, TODAY.minusDays(1));
        assertThatThrownBy(() -> service.current(5L)).hasMessage("This account has expired");
    }
}

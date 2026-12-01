package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.UnauthorizedException;
import com.rayvolt.backend.model.LoginResponse;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthService {
    public static final String INVALID_CREDENTIALS = "Invalid email or password";
    public static final String ACCOUNT_EXPIRED = "This account has expired";
    public static final String LOGIN_REQUIRED = "Login required";

    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final TokenService tokens;
    private final Clock clock;
    // Checked when the email is unknown, so both failures take about the same time.
    private final String unknownUserHash;

    public AuthService(UserAccountRepository users, PasswordEncoder passwords, TokenService tokens, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.tokens = tokens;
        this.clock = clock;
        this.unknownUserHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional(readOnly = true)
    public LoginResponse login(String email, String password) {
        Optional<UserAccount> found = users.findByEmail(UserAccount.normalizeEmail(email));
        boolean matches = passwords.matches(password, found.map(UserAccount::getPasswordHash).orElse(unknownUserHash));
        UserAccount user = found.filter(account -> matches)
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS));
        requireActive(user);
        return new LoginResponse(tokens.issue(user), user);
    }

    @Transactional(readOnly = true)
    public UserAccount current(Long id) {
        UserAccount user = users.findById(id).orElseThrow(() -> new UnauthorizedException(LOGIN_REQUIRED));
        requireActive(user);
        return user;
    }

    private void requireActive(UserAccount user) {
        if (!user.isActiveOn(LocalDate.now(clock))) {
            throw new UnauthorizedException(ACCOUNT_EXPIRED);
        }
    }
}

package com.rayvolt.backend.config;

import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-9")
class AdminBootstrapTest {
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);

    @Test
    void createsAnAdminWithAHashedPasswordWhenConfigured() {
        new AdminBootstrap(users, passwords, " Admin@Valdren.example ", "s3cret-pass").run(null);
        ArgumentCaptor<UserAccount> saved = ArgumentCaptor.forClass(UserAccount.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("admin@valdren.example");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.ADMIN);
        assertThat(saved.getValue().getEndDate()).isNull();
        assertThat(passwords.matches("s3cret-pass", saved.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void doesNothingWithoutBothEmailAndPassword() {
        new AdminBootstrap(users, passwords, "", "s3cret-pass").run(null);
        new AdminBootstrap(users, passwords, "admin@valdren.example", " ").run(null);
        verify(users, never()).save(any());
    }

    @Test
    void keepsAnExistingAccountUntouched() {
        when(users.existsByEmail("admin@valdren.example")).thenReturn(true);
        new AdminBootstrap(users, passwords, "admin@valdren.example", "s3cret-pass").run(null);
        verify(users, never()).save(any());
    }
}

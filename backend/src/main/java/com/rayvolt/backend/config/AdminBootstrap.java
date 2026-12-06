package com.rayvolt.backend.config;

import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creates the first admin from the environment, so no credentials live in the repository. */
@Component
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserAccountRepository users;
    private final PasswordEncoder passwords;
    private final String email;
    private final String password;

    public AdminBootstrap(UserAccountRepository users, PasswordEncoder passwords,
            @Value("${rayvolt.bootstrap.admin.email:}") String email,
            @Value("${rayvolt.bootstrap.admin.password:}") String password) {
        this.users = users;
        this.passwords = passwords;
        this.email = UserAccount.normalizeEmail(email);
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password == null || password.isBlank() || users.existsByEmail(email)) {
            return;
        }
        users.save(new UserAccount("Administrator", email, passwords.encode(password), Role.ADMIN, null));
        LOG.info("Created the bootstrap admin account");
    }
}

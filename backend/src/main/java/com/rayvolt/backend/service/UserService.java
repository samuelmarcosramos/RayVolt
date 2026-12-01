package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.List;

@Service
public class UserService {
    public static final String DUPLICATE_EMAIL = "An account with this email already exists";
    public static final String LAST_ADMIN = "At least one admin account must remain";

    private final UserAccountRepository users;
    private final PasswordEncoder passwords;

    public UserService(UserAccountRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
    }

    @Transactional(readOnly = true)
    public List<UserAccount> list() {
        return users.findAllByOrderByNameAscIdAsc();
    }

    @Transactional
    public UserAccount create(String name, String email, String password, Role role, LocalDate endDate) {
        if (users.existsByEmail(UserAccount.normalizeEmail(email))) {
            throw new ConflictException(DUPLICATE_EMAIL);
        }
        try {
            return users.saveAndFlush(new UserAccount(name, email, passwords.encode(password), role, endDate));
        } catch (DataIntegrityViolationException exception) {
            // Another request created the same email between the check and the insert.
            throw new ConflictException(DUPLICATE_EMAIL, exception);
        }
    }

    /** The new role is in tokens issued from the next login on. */
    @Transactional
    public UserAccount changeRole(Long id, Role role) {
        UserAccount user = users.findById(id).orElseThrow(() -> new NotFoundException("Account not found"));
        if (user.getRole() == Role.ADMIN && role != Role.ADMIN && users.lockAdmins().size() <= 1) {
            throw new ConflictException(LAST_ADMIN);
        }
        user.changeRole(role);
        return users.save(user);
    }
}

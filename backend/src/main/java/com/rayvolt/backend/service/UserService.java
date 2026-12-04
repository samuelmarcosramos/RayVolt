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
    public static final String CATEGORY_REQUIRED = "A USER account needs a rider category";
    public static final String CATEGORY_ONLY_FOR_USER = "Only USER accounts have a rider category";
    public static final String END_DATE_REQUIRED = "Contractor and visitor accounts need an end date";

    private final UserAccountRepository users;
    private final TripRiderRepository riders;
    private final PasswordEncoder passwords;

    public UserService(UserAccountRepository users, TripRiderRepository riders, PasswordEncoder passwords) {
        this.users = users;
        this.riders = riders;
        this.passwords = passwords;
    }

    @Transactional(readOnly = true)
    public List<UserAccount> list() {
        return users.findAllByOrderByNameAscIdAsc();
    }

    /** A USER is a rider: it gets the trip_riders row with the same id, valid until the account's end date. */
    @Transactional
    public UserAccount create(String name, String email, String password, Role role, LocalDate endDate,
            RiderCategory category) {
        requireRiderDetails(role, endDate, category);
        if (users.existsByEmail(UserAccount.normalizeEmail(email))) {
            throw new ConflictException(DUPLICATE_EMAIL);
        }
        UserAccount user;
        try {
            user = users.saveAndFlush(new UserAccount(name, email, passwords.encode(password), role, endDate));
        } catch (DataIntegrityViolationException exception) {
            // Another request created the same email between the check and the insert.
            throw new ConflictException(DUPLICATE_EMAIL, exception);
        }
        if (role == Role.USER) {
            riders.save(new TripRider(user.getId(), category, true, endDate));
        }
        return user;
    }

    private static void requireRiderDetails(Role role, LocalDate endDate, RiderCategory category) {
        if (role != Role.USER) {
            if (category != null) throw new BadRequestException(CATEGORY_ONLY_FOR_USER);
            return;
        }
        if (category == null) throw new BadRequestException(CATEGORY_REQUIRED);
        if (category.requiresDeposit() && endDate == null) throw new BadRequestException(END_DATE_REQUIRED);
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

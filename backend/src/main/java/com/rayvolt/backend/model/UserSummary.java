package com.rayvolt.backend.model;

import java.time.LocalDate;

/**
 * An account as the admin sees it. Contractors and visitors pay a deposit (PT-55). Only USER accounts ride, so
 * the rider category is left out for other roles, even when a role change kept the old rider row.
 */
public record UserSummary(Long id, String name, String email, Role role, LocalDate endDate,
        RiderCategory riderCategory, boolean paysDeposit) {
    public static UserSummary from(UserAccount user, RiderCategory riderCategory) {
        RiderCategory category = user.getRole() == Role.USER ? riderCategory : null;
        return new UserSummary(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.getEndDate(),
                category, category != null && category.requiresDeposit());
    }
}

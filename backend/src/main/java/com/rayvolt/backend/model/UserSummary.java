package com.rayvolt.backend.model;

import java.time.LocalDate;

/** An account as the admin sees it. Contractors and visitors pay a deposit (PT-55). */
public record UserSummary(Long id, String name, String email, Role role, LocalDate endDate,
        RiderCategory riderCategory, boolean paysDeposit) {
    public static UserSummary from(UserAccount user, RiderCategory riderCategory) {
        return new UserSummary(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.getEndDate(),
                riderCategory, riderCategory != null && riderCategory.requiresDeposit());
    }
}

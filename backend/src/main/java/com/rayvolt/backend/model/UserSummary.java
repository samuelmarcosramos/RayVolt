package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/**
 * An account as the admin sees it. Contractors and visitors pay a deposit (PT-55). Only USER accounts ride, so
 * the rider category is left out for other roles, even when a role change kept the old rider row.
 */
@Schema(description = "An account; riderCategory is null for roles other than USER, and CONTRACTOR and VISITOR pay a deposit", example = """
        {"id": 4, "name": "Ana Costa", "email": "ana.costa@valdren.example", "role": "USER", "endDate": "2027-06-30", "riderCategory": "CONTRACTOR", "paysDeposit": true}""")
public record UserSummary(Long id, String name, String email, Role role, LocalDate endDate,
        RiderCategory riderCategory, boolean paysDeposit) {
    public static UserSummary from(UserAccount user, RiderCategory riderCategory) {
        RiderCategory category = user.getRole() == Role.USER ? riderCategory : null;
        return new UserSummary(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.getEndDate(),
                category, category != null && category.requiresDeposit());
    }
}

package com.rayvolt.backend.model;

import java.time.LocalDate;

public record UserSummary(Long id, String name, String email, Role role, LocalDate endDate) {
    public static UserSummary from(UserAccount user) {
        return new UserSummary(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.getEndDate());
    }
}

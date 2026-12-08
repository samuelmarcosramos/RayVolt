package com.rayvolt.backend.model;

public record CurrentUser(Long id, String name, String email, Role role) {
    public static CurrentUser from(UserAccount user) {
        return new CurrentUser(user.getId(), user.getName(), user.getEmail(), user.getRole());
    }
}

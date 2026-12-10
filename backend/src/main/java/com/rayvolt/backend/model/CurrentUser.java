package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
@Schema(description = "The logged-in account with the role of its token", example = """

        {"id": 4, "name": "Ana Costa", "email": "ana.costa@valdren.example", "role": "USER"}""")

public record CurrentUser(Long id, String name, String email, Role role) {
    public static CurrentUser from(UserAccount user) {
        return new CurrentUser(user.getId(), user.getName(), user.getEmail(), user.getRole());
    }
}

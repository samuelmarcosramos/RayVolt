package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Bearer token valid for 8 hours and the logged-in account", example = """

        {"token": "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI0Iiwicm9sZSI6IlVTRVIifQ.c2lnbmF0dXJl", "expiresAt": "2026-12-10T17:30:00Z", "user": {"id": 4, "name": "Ana Costa", "email": "ana.costa@valdren.example", "role": "USER"}}""")

public record LoginResponse(String token, Instant expiresAt, CurrentUser user) {
    public LoginResponse(IssuedToken token, UserAccount user) {
        this(token.value(), token.expiresAt(), CurrentUser.from(user));
    }
}

package com.rayvolt.backend.model;

import java.time.Instant;

public record LoginResponse(String token, Instant expiresAt, CurrentUser user) {
    public LoginResponse(IssuedToken token, UserAccount user) {
        this(token.value(), token.expiresAt(), CurrentUser.from(user));
    }
}

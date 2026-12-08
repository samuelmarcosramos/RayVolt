package com.rayvolt.backend.model;

import java.time.Instant;

public record IssuedToken(String value, Instant expiresAt) { }

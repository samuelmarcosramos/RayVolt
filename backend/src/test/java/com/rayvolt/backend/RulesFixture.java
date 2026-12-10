package com.rayvolt.backend;

import com.rayvolt.backend.model.*;
import java.math.BigDecimal;
import java.time.Instant;

public final class RulesFixture {
    private RulesFixture() { }
    public static TripRules defaults() {
        return new TripRules(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                BigDecimal.ZERO, new BigDecimal("2.00"), new BigDecimal("20.00")),
                "synthetic-manager", Instant.parse("2026-11-25T10:00:00Z"));
    }
}

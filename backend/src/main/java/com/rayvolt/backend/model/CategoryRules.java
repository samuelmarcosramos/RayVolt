package com.rayvolt.backend.model;

import java.time.LocalTime;
import java.util.List;

/** The rules a client manager sets for one rider category (the rider's role). */
public record CategoryRules(RiderCategory category, int maxMinutes, LocalTime allowedFrom, LocalTime allowedUntil,
        String timeZone, List<String> allowedTypes) {
    public static CategoryRules from(TripPolicy policy) {
        return new CategoryRules(policy.getCategory(), policy.getMaxMinutes(), policy.getAllowedFrom(),
                policy.getAllowedUntil(), policy.getTimeZone(), policy.getAllowedTypes());
    }
}

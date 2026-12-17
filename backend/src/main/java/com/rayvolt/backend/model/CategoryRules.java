package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalTime;
import java.util.List;

/** The rules a client manager sets for one rider category (the rider's role). */
@Schema(description = "Max trip time, allowed hours and scooter types of a rider category; hours are times of day in timeZone", example = """
        {"category": "WORKER", "maxMinutes": 30, "allowedFrom": "07:00", "allowedUntil": "20:00", "timeZone": "Europe/Lisbon", "allowedTypes": ["standard", "patrol"]}""")
public record CategoryRules(RiderCategory category, int maxMinutes, LocalTime allowedFrom, LocalTime allowedUntil,
        String timeZone, List<String> allowedTypes) {
    public static CategoryRules from(TripPolicy policy) {
        return new CategoryRules(policy.getCategory(), policy.getMaxMinutes(), policy.getAllowedFrom(),
                policy.getAllowedUntil(), policy.getTimeZone(), policy.getAllowedTypes());
    }
}

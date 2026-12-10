package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalTime;

/** The rules a client manager sets for one rider category (the rider's role). */
@Schema(description = "Max trip time and allowed hours of a rider category; hours are times of day in timeZone", example = """
        {"category": "WORKER", "maxMinutes": 30, "allowedFrom": "07:00", "allowedUntil": "20:00", "timeZone": "Europe/Lisbon"}""")
public record CategoryRules(RiderCategory category, int maxMinutes, LocalTime allowedFrom, LocalTime allowedUntil,
        String timeZone) {
    public static CategoryRules from(TripPolicy policy) {
        return new CategoryRules(policy.getCategory(), policy.getMaxMinutes(), policy.getAllowedFrom(),
                policy.getAllowedUntil(), policy.getTimeZone());
    }
}

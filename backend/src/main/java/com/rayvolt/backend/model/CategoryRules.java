package com.rayvolt.backend.model;

/** The rules a client manager sets for one rider category (the rider's role). */
public record CategoryRules(RiderCategory category, int maxMinutes) {
    public static CategoryRules from(TripPolicy policy) {
        return new CategoryRules(policy.getCategory(), policy.getMaxMinutes());
    }
}

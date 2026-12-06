package com.rayvolt.backend.model;

import java.time.Instant;

public record ScooterLive(Long scooterId, String type, ScooterStatus status, Integer battery, Double lat, Double lon,
        PositionStatus positionStatus, Long hubId, String hubName, boolean fault, Instant lastSeen,
        boolean lowBattery) {

    public static ScooterLive of(Scooter scooter, ScooterState state, String hubName) {
        if (state == null) {
            return new ScooterLive(scooter.getId(), scooter.getType(), scooter.getStatus(), null, null, null, null,
                    scooter.getHubId(), hubName, false, null, false);
        }
        return new ScooterLive(scooter.getId(), scooter.getType(), scooter.getStatus(), state.getBattery(),
                state.getLat(), state.getLon(), state.getPositionStatus(), scooter.getHubId(), hubName,
                state.isFault(), state.getReceivedAt(), state.getBattery() < Scooter.MINIMUM_BATTERY_PERCENT);
    }
}

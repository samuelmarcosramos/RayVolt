package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(description = "Latest telemetry of a scooter joined with its fleet data", example = """

        {"scooterId": 12, "type": "Standard", "status": "AVAILABLE", "battery": 86, "lat": 40.6331, "lon": -8.6594, "positionStatus": "AT_HUB", "hubId": 1, "hubName": "North Gate", "fault": false, "lastSeen": "2026-12-10T10:00:05Z", "lowBattery": false}""")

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

package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
@Schema(description = "A scooter the rider can book or start now, at a hub and above the minimum battery", example = """

        {"id": 12, "type": "Standard", "hubId": 1, "status": "AVAILABLE", "batteryPercent": 86}""")

public record AvailableScooter(Long id, String type, Long hubId, ScooterStatus status, Integer batteryPercent) {
}

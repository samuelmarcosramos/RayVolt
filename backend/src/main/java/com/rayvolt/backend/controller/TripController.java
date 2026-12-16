package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.DamageReport;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.service.TripEndService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
@SecurityRequirement(name = "bearer")
@Tag(name = "trips")
public class TripController {
    private final TripEndService service;

    public TripController(TripEndService service) { this.service = service; }

    @PostMapping("/{id}/end")
    @Operation(summary = "End a trip", description = "Saves end time, telemetry position and distance, "
            + "and applicable charges. Locks the scooter first and waits for its stationary telemetry, "
            + "so the trip ends where the scooter stopped. "
            + "The response includes endedAt, endHubId, endLat, endLon, kmRidden, overtimeMinutes, "
            + "overtimeCharge, noHubCharge, totalCharge and depositSettlement in EUR. Overtime is charged per started minute after "
            + "the stored maximum duration plus five minutes; ending outside a hub adds EUR 5.00. "
            + "A correct end releases the full sandbox hold. Overtime and no-hub charges are captured up to the held amount, "
            + "and the remainder is released atomically with the trip end. depositSettlement is null if no hold was made "
            + "or a damage report is awaiting a technician; otherwise it contains heldAmount, capturedAmount and releasedAmount. "
            + "A telemetry fault sends the scooter to maintenance with TELEMETRY cause. "
            + "The optional body {\"reportDamage\": true, \"damageDescription\": \"...\"} reports damage: "
            + "it opens a MEDIUM priority REPAIR ticket for the scooter, which then goes to maintenance. "
            + "No damage charge is taken and a held deposit stays on hold. "
            + "Requires the authenticated rider: returns 400 for a damage report without a description or with more than 500 characters, "
            + "401 without login, 403 for another rider, 404 for an unknown trip or 409 for an ended trip, missing ride telemetry, "
            + "an unlock the scooter has not confirmed yet, a lock the scooter did not confirm or refused, "
            + "or no locked, stationary telemetry after the lock. "
            + "No trip end, charge or ticket is saved in those cases.")
    @ApiResponse(responseCode = "200", description = "The ended trip with its charges")
    @ApiResponse(responseCode = "400", description = "Describe the damage to report it\n" + "Damage description must have at most 500 characters")
    @ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED + "\n" + "Only the rider can end this trip")
    @ApiResponse(responseCode = "404", description = "Trip not found")
    @ApiResponse(responseCode = "409", description = "Trip has already ended\n" + "Wait for the scooter to confirm the unlock before ending the trip\n" + "The scooter did not confirm the lock\n" + "The scooter refused the lock: SCOOTER_FAULT\n" + "Wait for locked, stationary telemetry before ending the trip\n" + "Trip requires telemetry from the current ride. The scooter is locked, press End trip again.\n"
            + "Wait for stationary telemetry before ending the trip. The scooter is locked, press End trip again.\n"
            + "Telemetry references an unknown hub. The scooter is locked, press End trip again.\n"
            + "Deposit hold is already settled. The scooter is locked, press End trip again.")
    public Trip end(@Parameter(description = "Id of the trip", example = "57") @PathVariable Long id,
            Principal principal, @RequestBody(required = false) EndRequest request) {
        Long riderId = UserIdentity.requireId(principal);
        if (request == null || !Boolean.TRUE.equals(request.reportDamage())) return service.endForRider(id, riderId);
        return service.endForRider(id, riderId, new DamageReport(request.damageDescription()));
    }

    @Schema(description = "Optional damage report; damageDescription is required when reportDamage is true", example = """
            {"reportDamage": true, "damageDescription": "Front light is broken"}""")
    public record EndRequest(Boolean reportDamage, String damageDescription) { }
}

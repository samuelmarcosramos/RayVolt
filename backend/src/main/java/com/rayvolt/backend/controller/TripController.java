package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.service.TripService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
public class TripController {
    private final TripService service;

    public TripController(TripService service) { this.service = service; }

    @PostMapping("/{id}/end")
    @Operation(summary = "End a trip", description = "Saves end time, telemetry position and distance, "
            + "and applicable charges. Requests a scooter lock after commit. "
            + "The response includes endedAt, endHubId, endLat, endLon, kmRidden, overtimeMinutes, "
            + "overtimeCharge, noHubCharge, damageCharge, totalCharge and depositSettlement in EUR. "
            + "Overtime, grace, no-hub and damage fees use the trip's stored rules. "
            + "A correct end releases the full sandbox hold. Charges are captured up to the held amount "
            + "and the remainder is released atomically with the trip end. depositSettlement is null "
            + "when no deposit was held; otherwise it contains heldAmount, capturedAmount and releasedAmount. "
            + "The telemetry fault flag temporarily stands in for reported damage and sends the "
            + "scooter to maintenance with TELEMETRY cause. Physical lock confirmation is asynchronous. "
            + "Requires the authenticated rider: returns 401 without login, 403 for another rider, 404 for an unknown trip or 409 for an ended trip, missing ride telemetry, "
            + "or MOVING telemetry. Retry with stationary telemetry before any trip end or charge is saved.")
    public Trip end(@PathVariable Long id, Principal principal) { return service.endForRider(id, UserIdentity.requireId(principal)); }
}

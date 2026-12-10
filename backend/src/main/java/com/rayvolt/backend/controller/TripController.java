package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.service.TripEndService;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
public class TripController {
    private final TripEndService service;

    public TripController(TripEndService service) { this.service = service; }

    @PostMapping("/{id}/end")
    @Operation(summary = "End a trip", description = "Saves end time, telemetry position and distance, "
            + "and applicable charges. Locks the scooter first and waits for its stationary telemetry, "
            + "so the trip ends where the scooter stopped. "
            + "The response includes endedAt, endHubId, endLat, endLon, kmRidden, overtimeMinutes, "
            + "overtimeCharge and noHubCharge in EUR. Overtime is charged per started minute after "
            + "the stored maximum duration plus five minutes; ending outside a hub adds EUR 5.00. "
            + "The telemetry fault flag temporarily stands in for reported damage and sends the "
            + "scooter to maintenance with TELEMETRY cause. "
            + "Requires the authenticated rider: returns 401 without login, 403 for another rider, 404 for an unknown trip or 409 for an ended trip, missing ride telemetry, "
            + "an unlock the scooter has not confirmed yet, a lock the scooter did not confirm or refused, "
            + "or no locked, stationary telemetry after the lock. "
            + "No trip end or charge is saved in those cases.")
    public Trip end(@PathVariable Long id, Principal principal) { return service.endForRider(id, UserIdentity.requireId(principal)); }
}

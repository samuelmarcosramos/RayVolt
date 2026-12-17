package com.rayvolt.backend.controller;

import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.service.TripStartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
@SecurityRequirement(name = "bearer")
@Tag(name = "trips")
public class TripStartController {
    private final TripStartService service;

    public TripStartController(TripStartService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Start a trip", description = "Riders (USER) only. Starts an available scooter at a hub or "
            + "the rider's unexpired reservation. The authenticated principal name is the persisted rider ID. "
            + "Policy, pricing and deposit requirements come from server data. Holds EUR 20 in the local "
            + "payment sandbox for contractors and visitors before starting. Requests UNLOCK after commit and confirms it before returning success. Rejected unlocks cancel the attempt and release its hold. "
            + "Returns 401 without authentication, 403 for account or policy restrictions, 404 for an "
            + "unknown scooter and 409 for unavailable scooters, low battery or a failed deposit.")
    @ApiResponse(responseCode = "201", description = "Trip started and the scooter unlocked")
    @ApiResponse(responseCode = "400", description = BookingController.SCOOTER_ID_INVALID)
    @ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
    @ApiResponse(responseCode = "403", description = BookingController.RIDE_FORBIDDEN)
    @ApiResponse(responseCode = "404", description = "Scooter not found")
    @ApiResponse(responseCode = "409", description = "Rider already has an active trip\n" + "Scooter must be available or reserved by this rider\n" + "Booking belongs to another rider or has expired\n" + "Rider has a booking for another scooter\n" + "Current scooter telemetry is required\n" + BookingController.READY_AT_HUB + "\n" + BookingController.LOW_BATTERY + "\n" + "Scooter already has an active trip\n" + "You have a pending penalty charge of 3.50 EUR. Top up your company card balance before starting a new trip.\n" + "Deposit hold failed: insufficient sandbox balance\n" + "Unlock confirmation is delayed. Check your active trip before trying again.\n" + "Unlock confirmation did not match this scooter. Check your active trip.\n" + "Scooter rejected the unlock: NO_BATTERY")
    public Trip start(Principal principal, @Valid @RequestBody StartRequest request) {
        return service.start(UserIdentity.requireId(principal), request.scooterId());
    }

    @Schema(description = "The scooter to start, available at a hub or booked by this rider", example = """
            {"scooterId": 12}""")
    public record StartRequest(@NotNull @Positive Long scooterId) { }
}

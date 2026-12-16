package com.rayvolt.backend.controller;

import com.rayvolt.backend.service.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterStateChange;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.service.FleetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/scooters/{id}")
@SecurityRequirement(name = "bearer")
@Tag(name = "scooters")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "404", description = "Scooter not found")
public class ScooterLifecycleController {
    private final FleetService service;

    public ScooterLifecycleController(FleetService service) {
        this.service = service;
    }

    @PatchMapping("/state")
    @Operation(summary = "Change scooter state", description = "Operators only. Changes the scooter state and records "
            + "the operator cause. RESERVED and IN_USE are set only by the booking and trip flows. Returns 409 for a "
            + "change that is not allowed.")
    @ApiResponse(responseCode = "200", description = "The scooter in its new state")
    @ApiResponse(responseCode = "400", description = "status: must not be null")
    @ApiResponse(responseCode = "403", description = FleetController.OPERATORS_ONLY)
    @ApiResponse(responseCode = "409", description = "Reservations and rides must use the booking and trip flows\n" + "Cannot change scooter state from RETIRED to AVAILABLE\n" + "Destination hub is full")
    public Scooter changeStatus(@Parameter(description = FleetController.SCOOTER_ID, example = "12") @PathVariable Long id,
            @Valid @RequestBody StateChangeRequest request) {
        return service.changeOperatorStatus(id, request.status());
    }

    @GetMapping("/state-history")
    @Operation(summary = "Read scooter state history", description = "Operators, technicians and client managers. "
            + "Returns the state changes of a scooter, oldest first, with what caused each one.")
    @ApiResponse(responseCode = "200", description = "State changes, oldest first")
    @ApiResponse(responseCode = "403", description = FleetController.FLEET_READERS)
    public List<ScooterStateChange> history(
            @Parameter(description = FleetController.SCOOTER_ID, example = "12") @PathVariable Long id) {
        return service.history(id);
    }

    @Schema(description = "The new state: AVAILABLE, MAINTENANCE or RETIRED", example = """
            {"status": "MAINTENANCE"}""")
    public record StateChangeRequest(@NotNull ScooterStatus status) {
    }
}
